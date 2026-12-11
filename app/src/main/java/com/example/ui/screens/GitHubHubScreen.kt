package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.data.AstraUserSettings
import com.example.core.data.GitHubDownloadMode
import com.example.core.data.GitHubDownloadRecord
import com.example.core.data.GitHubDownloadStatus
import com.example.core.data.UiState
import com.example.core.tools.GitHubPullRequest
import com.example.core.tools.GitHubService
import com.example.core.tools.GitHubWorkflowInfo
import com.example.core.tools.GitHubWorkflowRun
import com.example.ui.components.AstraEmptyState
import com.example.ui.viewmodel.GitHubHubTab
import com.example.ui.viewmodel.GitHubHubUiState
import java.io.File

@Composable
fun GitHubHubScreen(
    hubState: GitHubHubUiState,
    downloadsState: UiState<List<GitHubDownloadRecord>>,
    settings: AstraUserSettings,
    onBack: () -> Unit,
    onSelectTab: (GitHubHubTab) -> Unit,
    onSearch: (String) -> Unit,
    onSelectRepo: (owner: String, repo: String) -> Unit,
    onUpdateConfig: (branch: String?, mode: GitHubDownloadMode?, extensionFilter: String?) -> Unit,
    onSaveProcessSettings: (token: String, autoImport: Boolean, showNotifications: Boolean) -> Unit,
    onClearToken: () -> Unit,
    onStartDownload: (
        owner: String,
        repo: String,
        branch: String,
        mode: GitHubDownloadMode,
        extensionFilter: String,
        assetUrl: String?,
        assetName: String?
    ) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (GitHubDownloadRecord) -> Unit,
    onExportToUri: (localPath: String, targetUri: Uri) -> Unit,
    onShareDownload: (String) -> Unit,
    onOpenImportedProject: (String) -> Unit,
    onRefreshRequestsAndActions: (owner: String, repo: String) -> Unit,
    onPushAndOptionalPr: (
        ownerRepoRaw: String,
        targetBranch: String,
        baseBranch: String,
        filePath: String,
        fileContent: String,
        commitMessage: String,
        createPullRequest: Boolean,
        prTitle: String,
        prBody: String
    ) -> Unit,
    onCreatePrOnly: (
        ownerRepoRaw: String,
        headBranch: String,
        baseBranch: String,
        title: String,
        bodyText: String
    ) -> Unit,
    onTriggerWorkflow: (owner: String, repo: String, workflowId: Long, ref: String) -> Unit,
    onManageRun: (owner: String, repo: String, runId: Long, cancel: Boolean) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var queryInput by remember { mutableStateOf(hubState.query) }
    var filterInput by remember { mutableStateOf(hubState.extensionFilter) }
    var showTokenSettings by remember { mutableStateOf(false) }
    var tokenInput by remember(settings.gitHubToken) { mutableStateOf(settings.gitHubToken) }
    var autoImportPref by remember(settings.gitHubAutoImportToProject) {
        mutableStateOf(settings.gitHubAutoImportToProject)
    }
    var notifyPref by remember(settings.gitHubDownloadNotifications) {
        mutableStateOf(settings.gitHubDownloadNotifications)
    }
    var pendingExportPath by remember { mutableStateOf<String?>(null) }

    // Push & PR state
    var pushOwnerRepo by remember {
        mutableStateOf(
            hubState.pushDraftOwnerRepo.ifBlank {
                hubState.selectedRepo?.summary?.fullName.orEmpty()
            }
        )
    }
    var pushTargetBranch by remember { mutableStateOf("astra-update") }
    var pushBaseBranch by remember { mutableStateOf(hubState.selectedBranch.ifBlank { "main" }) }
    var pushFilePath by remember { mutableStateOf(hubState.pushDraftFilePath.ifBlank { "README.md" }) }
    var pushFileContent by remember { mutableStateOf(hubState.pushDraftContent) }
    var pushCommitMessage by remember { mutableStateOf("Update via ZOODO ASTRA AI") }
    var alsoCreatePr by remember { mutableStateOf(true) }
    var prTitleInput by remember { mutableStateOf("") }
    var prBodyInput by remember { mutableStateOf("") }

    var standAloneHeadBranch by remember { mutableStateOf("astra-update") }
    var standAloneBaseBranch by remember { mutableStateOf(hubState.selectedBranch.ifBlank { "main" }) }
    var standAlonePrTitle by remember { mutableStateOf("") }
    var standAlonePrBody by remember { mutableStateOf("") }

    var actionDispatchRef by remember { mutableStateOf(hubState.selectedBranch.ifBlank { "main" }) }

    LaunchedEffect(hubState.pushDraftOwnerRepo, hubState.pushDraftFilePath, hubState.pushDraftContent) {
        if (hubState.pushDraftOwnerRepo.isNotBlank()) {
            pushOwnerRepo = hubState.pushDraftOwnerRepo
        }
        if (hubState.pushDraftFilePath.isNotBlank()) {
            pushFilePath = hubState.pushDraftFilePath
        }
        if (hubState.pushDraftContent.isNotBlank()) {
            pushFileContent = hubState.pushDraftContent
        }
    }

    LaunchedEffect(hubState.selectedRepo?.summary?.fullName, hubState.selectedBranch) {
        val repoFullName = hubState.selectedRepo?.summary?.fullName
        if (!repoFullName.isNullOrBlank() && pushOwnerRepo.isBlank()) {
            pushOwnerRepo = repoFullName
        }
        val branch = hubState.selectedBranch.ifBlank { "main" }
        pushBaseBranch = branch
        standAloneBaseBranch = branch
        actionDispatchRef = branch
    }

    val activeParsedRepo = remember(pushOwnerRepo, hubState.selectedRepo?.summary?.fullName) {
        GitHubService.parseOwnerRepo(pushOwnerRepo)
            ?: hubState.selectedRepo?.summary?.let { it.owner to it.name }
    }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val path = pendingExportPath
        pendingExportPath = null
        if (uri != null && !path.isNullOrBlank()) {
            onExportToUri(path, uri)
        }
    }

    var pendingStartAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingStartAction?.invoke()
        pendingStartAction = null
    }

    fun runWithOptionalNotificationPerm(action: () -> Unit) {
        if (notifyPref && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingStartAction = action
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        action()
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("github_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Column {
                            Text("GitHub Workspace", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                text = "Download repos, push commits, open Pull Requests & run Actions",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Tab Switcher: Download | Push & Requests | Actions
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GitHubHubTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            GitHubHubTab.DOWNLOAD -> Icons.Filled.CloudDownload
                            GitHubHubTab.REQUESTS -> Icons.Filled.CloudUpload
                            GitHubHubTab.ACTIONS -> Icons.Filled.PlayArrow
                        }
                        FilterChip(
                            selected = hubState.activeTab == tab,
                            onClick = { onSelectTab(tab) },
                            leadingIcon = {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("github_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }

            // Search / Repo URL Bar
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Find Repository or Paste GitHub URL", style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "KhronosGroup/glTF-Sample-Assets",
                                "square/okhttp",
                                "kotlin multiplatform sample",
                                "3d model obj"
                            ).forEach { chipQuery ->
                                FilterChip(
                                    selected = queryInput == chipQuery,
                                    onClick = {
                                        queryInput = chipQuery
                                        onSearch(chipQuery)
                                    },
                                    label = { Text(chipQuery) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = queryInput,
                                onValueChange = { queryInput = it },
                                label = { Text("owner/repo, URL, or search query") },
                                placeholder = { Text("e.g., https://github.com/owner/repo") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("github_search_input")
                            )
                            Button(
                                onClick = { onSearch(queryInput) },
                                enabled = queryInput.isNotBlank() && !hubState.isSearching,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("github_search_button")
                            ) {
                                if (hubState.isSearching) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text("Search")
                                }
                            }
                        }

                        hubState.searchError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Token Quick Banner on Write Tabs (Requests / Actions)
            if (hubState.activeTab != GitHubHubTab.DOWNLOAD && !settings.isGitHubTokenConfigured) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "GitHub Token Needed for Push, PR Creation & Actions Dispatch",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "You can view public Pull Requests and workflow runs without a token. Add a GitHub Personal Access Token (repo + workflow scopes) to push commits or trigger actions.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = tokenInput,
                                    onValueChange = { tokenInput = it },
                                    label = { Text("GitHub PAT (ghp_… or github_pat_…)") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("github_quick_token_input")
                                )
                                Button(
                                    onClick = {
                                        onSaveProcessSettings(tokenInput, autoImportPref, notifyPref)
                                    },
                                    enabled = tokenInput.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("github_quick_save_token_button")
                                ) {
                                    Text("Save")
                                }
                            }
                        }
                    }
                }
            }

            when (hubState.activeTab) {
                GitHubHubTab.DOWNLOAD -> {
                    // Configure Download Process Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showTokenSettings = !showTokenSettings },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Configure Download Process", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "Mode, file filter, notifications & optional GitHub token",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Filled.ExpandMore, contentDescription = "Toggle token settings")
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        GitHubDownloadMode.IMPORT_PROJECT,
                                        GitHubDownloadMode.SOURCE_ZIP
                                    ).forEach { mode ->
                                        FilterChip(
                                            selected = hubState.selectedMode == mode,
                                            onClick = { onUpdateConfig(null, mode, null) },
                                            label = { Text(mode.label) }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = filterInput,
                                    onValueChange = {
                                        filterInput = it
                                        onUpdateConfig(null, null, it)
                                    },
                                    label = { Text("File Extension Filter (optional)") },
                                    placeholder = { Text("e.g., kt,py,ts,md,obj (leave empty for all code)") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("github_filter_input")
                                )

                                AnimatedVisibility(visible = showTokenSettings) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = tokenInput,
                                            onValueChange = { tokenInput = it },
                                            label = { Text("GitHub Personal Access Token (optional)") },
                                            placeholder = { Text("ghp_… (for private repos, push, PRs & Actions)") },
                                            leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                                            visualTransformation = PasswordVisualTransformation(),
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("github_token_input")
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Live download notification", style = MaterialTheme.typography.bodyMedium)
                                            Switch(
                                                checked = notifyPref,
                                                onCheckedChange = { notifyPref = it }
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Auto-import source into Projects", style = MaterialTheme.typography.bodyMedium)
                                            Switch(
                                                checked = autoImportPref,
                                                onCheckedChange = { autoImportPref = it }
                                            )
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    onSaveProcessSettings(tokenInput, autoImportPref, notifyPref)
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Text("Save Process Config")
                                            }
                                            if (settings.isGitHubTokenConfigured) {
                                                OutlinedButton(
                                                    onClick = {
                                                        tokenInput = ""
                                                        onClearToken()
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Text("Clear Token")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Selected Repo Details & Release Assets
                    hubState.selectedRepo?.let { details ->
                        item {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.5.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(20.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = details.summary.fullName,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${details.summary.language} • ★ ${details.summary.stars}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                        if (hubState.isLoadingDetails) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        }
                                    }

                                    if (details.summary.description.isNotBlank()) {
                                        Text(details.summary.description, style = MaterialTheme.typography.bodySmall)
                                    }

                                    if (details.branches.isNotEmpty()) {
                                        Text("Select Branch / Ref", style = MaterialTheme.typography.labelLarge)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            details.branches.forEach { branch ->
                                                FilterChip(
                                                    selected = hubState.selectedBranch == branch,
                                                    onClick = { onUpdateConfig(branch, null, null) },
                                                    label = { Text(branch) }
                                                )
                                            }
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            runWithOptionalNotificationPerm {
                                                onStartDownload(
                                                    details.summary.owner,
                                                    details.summary.name,
                                                    hubState.selectedBranch,
                                                    hubState.selectedMode,
                                                    filterInput,
                                                    null,
                                                    null
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("github_start_download_button")
                                    ) {
                                        Icon(Icons.Filled.CloudDownload, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Start Download (${hubState.selectedBranch})")
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                pushOwnerRepo = details.summary.fullName
                                                onSelectTab(GitHubHubTab.REQUESTS)
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Text("Push / PRs")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                pushOwnerRepo = details.summary.fullName
                                                onSelectTab(GitHubHubTab.ACTIONS)
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Text("Actions")
                                        }
                                    }

                                    val release = details.latestRelease
                                    if (release != null && release.assets.isNotEmpty()) {
                                        Text(
                                            text = "Latest Release (${release.tagName}) Assets",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                        release.assets.take(6).forEach { asset ->
                                            val sizeLabel = if (asset.sizeBytes > 0L) {
                                                String.format("%.2f MB", asset.sizeBytes / (1024.0 * 1024.0))
                                            } else {
                                                "Asset"
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = MaterialTheme.colorScheme.surface,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        runWithOptionalNotificationPerm {
                                                            onStartDownload(
                                                                details.summary.owner,
                                                                details.summary.name,
                                                                release.tagName,
                                                                GitHubDownloadMode.RELEASE_ASSET,
                                                                "",
                                                                asset.downloadUrl,
                                                                asset.name
                                                            )
                                                        }
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = asset.name,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = sizeLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    TextButton(
                                                        onClick = {
                                                            runWithOptionalNotificationPerm {
                                                                onStartDownload(
                                                                    details.summary.owner,
                                                                    details.summary.name,
                                                                    release.tagName,
                                                                    GitHubDownloadMode.RELEASE_ASSET,
                                                                    "",
                                                                    asset.downloadUrl,
                                                                    asset.name
                                                                )
                                                            }
                                                        }
                                                    ) {
                                                        Text(
                                                            if (asset.name.endsWith(".apk", ignoreCase = true)) "Open" else "Download"
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Search Results List
                    if (hubState.searchResults.isNotEmpty()) {
                        item {
                            Text("Repositories Found", style = MaterialTheme.typography.titleLarge)
                        }
                        items(hubState.searchResults, key = { it.fullName }) { repo ->
                            val isSelected = hubState.selectedRepo?.summary?.fullName == repo.fullName
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .clickable { onSelectRepo(repo.owner, repo.name) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(repo.fullName, style = MaterialTheme.typography.titleMedium)
                                        if (repo.description.isNotBlank()) {
                                            Text(
                                                text = repo.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = repo.language,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Filled.Star,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(13.dp),
                                                    tint = MaterialTheme.colorScheme.secondary
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text("${repo.stars}", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onSelectRepo(repo.owner, repo.name) },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Configure")
                                    }
                                }
                            }
                        }
                    }

                    // Active Queue & Download History
                    item {
                        Text("Download Queue & History", style = MaterialTheme.typography.titleLarge)
                    }

                    when (downloadsState) {
                        is UiState.Loading -> item {
                            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }

                        is UiState.Error -> item {
                            Text(downloadsState.message, color = MaterialTheme.colorScheme.error)
                        }

                        is UiState.Success -> {
                            if (downloadsState.data.isEmpty()) {
                                item {
                                    AstraEmptyState(
                                        icon = Icons.Filled.CloudDownload,
                                        title = "No GitHub downloads yet",
                                        subtitle = "Search any repository or paste a GitHub link above to stream its archive and import source files."
                                    )
                                }
                            } else {
                                items(downloadsState.data, key = { it.id }) { dl ->
                                    GitHubDownloadItemCard(
                                        record = dl,
                                        onCancel = { onCancelDownload(dl.id) },
                                        onOpenProject = { dl.importedProjectId?.let(onOpenImportedProject) },
                                        onSaveToPhone = {
                                            val path = dl.localFilePath ?: return@GitHubDownloadItemCard
                                            pendingExportPath = path
                                            safExportLauncher.launch(File(path).name)
                                        },
                                        onShare = {
                                            dl.localFilePath?.let(onShareDownload)
                                        },
                                        onDelete = { onDeleteDownload(dl) }
                                    )
                                }
                            }
                        }
                    }
                }

                GitHubHubTab.REQUESTS -> {
                    // Push File / Commit & Open Pull Request Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Push Commit & Open Pull Request", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Commit a file directly to a branch on GitHub and optionally open a Pull Request page.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                OutlinedTextField(
                                    value = pushOwnerRepo,
                                    onValueChange = { pushOwnerRepo = it },
                                    label = { Text("Repository (owner/repo or URL)") },
                                    placeholder = { Text("e.g., octocat/Hello-World") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("github_push_repo_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = pushTargetBranch,
                                        onValueChange = { pushTargetBranch = it },
                                        label = { Text("Target Branch") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("github_push_branch_input")
                                    )
                                    OutlinedTextField(
                                        value = pushBaseBranch,
                                        onValueChange = { pushBaseBranch = it },
                                        label = { Text("Base Branch") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                OutlinedTextField(
                                    value = pushFilePath,
                                    onValueChange = { pushFilePath = it },
                                    label = { Text("File Path in Repository") },
                                    placeholder = { Text("src/Main.kt or models/asset.obj") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("github_push_filepath_input")
                                )

                                OutlinedTextField(
                                    value = pushFileContent,
                                    onValueChange = { pushFileContent = it },
                                    label = { Text("File Content to Push") },
                                    minLines = 4,
                                    maxLines = 9,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("github_push_content_input")
                                )

                                OutlinedTextField(
                                    value = pushCommitMessage,
                                    onValueChange = { pushCommitMessage = it },
                                    label = { Text("Commit Message") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Also open a Pull Request (when branch differs from base)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = alsoCreatePr,
                                        onCheckedChange = { alsoCreatePr = it }
                                    )
                                }

                                AnimatedVisibility(visible = alsoCreatePr) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = prTitleInput,
                                            onValueChange = { prTitleInput = it },
                                            label = { Text("Pull Request Title") },
                                            placeholder = { Text("Defaults to commit message") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = prBodyInput,
                                            onValueChange = { prBodyInput = it },
                                            label = { Text("Pull Request Description (optional)") },
                                            minLines = 2,
                                            maxLines = 4,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        onPushAndOptionalPr(
                                            pushOwnerRepo,
                                            pushTargetBranch,
                                            pushBaseBranch,
                                            pushFilePath,
                                            pushFileContent,
                                            pushCommitMessage,
                                            alsoCreatePr,
                                            prTitleInput,
                                            prBodyInput
                                        )
                                    },
                                    enabled = !hubState.isPushBusy && pushOwnerRepo.isNotBlank() && pushFilePath.isNotBlank(),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("github_push_button")
                                ) {
                                    if (hubState.isPushBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Pushing to GitHub…")
                                    } else {
                                        Icon(Icons.Filled.CloudUpload, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            if (alsoCreatePr && pushTargetBranch.trim() != pushBaseBranch.trim()) {
                                                "Push Commit & Open Pull Request"
                                            } else {
                                                "Push Commit to GitHub"
                                            }
                                        )
                                    }
                                }

                                hubState.requestOrActionMessage?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    hubState.lastPushResult?.commitHtmlUrl?.takeIf { it.isNotBlank() }?.let { commitUrl ->
                                        OutlinedButton(
                                            onClick = { onOpenExternalUrl(commitUrl) },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Open Commit Page")
                                        }
                                    }
                                    hubState.lastCreatedPr?.htmlUrl?.takeIf { it.isNotBlank() }?.let { prUrl ->
                                        Button(
                                            onClick = { onOpenExternalUrl(prUrl) },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Open PR #${hubState.lastCreatedPr.number}")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Create Pull Request Only Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Create Pull Request from Existing Branches", style = MaterialTheme.typography.titleMedium)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = standAloneHeadBranch,
                                        onValueChange = { standAloneHeadBranch = it },
                                        label = { Text("Compare (Head) Branch") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = standAloneBaseBranch,
                                        onValueChange = { standAloneBaseBranch = it },
                                        label = { Text("Base Branch") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                OutlinedTextField(
                                    value = standAlonePrTitle,
                                    onValueChange = { standAlonePrTitle = it },
                                    label = { Text("Pull Request Title") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = standAlonePrBody,
                                    onValueChange = { standAlonePrBody = it },
                                    label = { Text("Description (optional)") },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    onClick = {
                                        onCreatePrOnly(
                                            pushOwnerRepo,
                                            standAloneHeadBranch,
                                            standAloneBaseBranch,
                                            standAlonePrTitle,
                                            standAlonePrBody
                                        )
                                    },
                                    enabled = !hubState.isPushBusy && standAlonePrTitle.isNotBlank() && standAloneHeadBranch.isNotBlank(),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("github_create_pr_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.CallSplit, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Open Pull Request")
                                }
                            }
                        }
                    }

                    // Pull Requests List Header
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pull Requests", style = MaterialTheme.typography.titleLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                activeParsedRepo?.let { (owner, repo) ->
                                    OutlinedButton(
                                        onClick = { onRefreshRequestsAndActions(owner, repo) },
                                        enabled = !hubState.isLoadingRequestsOrActions,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Refresh")
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenExternalUrl("https://github.com/$owner/$repo/pulls") },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("PRs Page")
                                    }
                                }
                            }
                        }
                    }

                    if (hubState.isLoadingRequestsOrActions) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    } else if (hubState.pullRequests.isEmpty()) {
                        item {
                            AstraEmptyState(
                                icon = Icons.AutoMirrored.Filled.CallSplit,
                                title = "No Pull Requests loaded",
                                subtitle = "Search or enter owner/repo above and tap Refresh, or push a branch to open a new Pull Request."
                            )
                        }
                    } else {
                        items(hubState.pullRequests, key = { it.number }) { pr ->
                            GitHubPullRequestCard(
                                pr = pr,
                                onOpenUrl = { onOpenExternalUrl(pr.htmlUrl) }
                            )
                        }
                    }
                }

                GitHubHubTab.ACTIONS -> {
                    // Actions Control Bar
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("GitHub Actions & Workflows", style = MaterialTheme.typography.titleMedium)
                                OutlinedTextField(
                                    value = pushOwnerRepo,
                                    onValueChange = { pushOwnerRepo = it },
                                    label = { Text("Repository (owner/repo or URL)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = actionDispatchRef,
                                    onValueChange = { actionDispatchRef = it },
                                    label = { Text("Dispatch Branch / Tag Ref") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            activeParsedRepo?.let { (owner, repo) ->
                                                onRefreshRequestsAndActions(owner, repo)
                                            }
                                        },
                                        enabled = activeParsedRepo != null && !hubState.isLoadingRequestsOrActions,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("github_refresh_actions_button")
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Load Actions")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            activeParsedRepo?.let { (owner, repo) ->
                                                onOpenExternalUrl("https://github.com/$owner/$repo/actions")
                                            }
                                        },
                                        enabled = activeParsedRepo != null,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("github_open_actions_browser_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Actions Page")
                                    }
                                }

                                hubState.requestOrActionMessage?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    }

                    // Workflows List
                    item {
                        Text("Workflows", style = MaterialTheme.typography.titleLarge)
                    }

                    if (hubState.isLoadingRequestsOrActions && hubState.workflows.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    } else if (hubState.workflows.isEmpty()) {
                        item {
                            AstraEmptyState(
                                icon = Icons.Filled.PlayArrow,
                                title = "No Workflows found",
                                subtitle = "Select a repository with .github/workflows files and tap Load Actions."
                            )
                        }
                    } else {
                        items(hubState.workflows, key = { it.id }) { workflow ->
                            GitHubWorkflowCard(
                                workflow = workflow,
                                branchRef = actionDispatchRef.ifBlank { "main" },
                                onTrigger = {
                                    activeParsedRepo?.let { (owner, repo) ->
                                        onTriggerWorkflow(
                                            owner,
                                            repo,
                                            workflow.id,
                                            actionDispatchRef.ifBlank { "main" }
                                        )
                                    }
                                },
                                onOpenUrl = {
                                    val url = workflow.htmlUrl.ifBlank {
                                        activeParsedRepo?.let { (o, r) -> "https://github.com/$o/$r/actions" }.orEmpty()
                                    }
                                    if (url.isNotBlank()) onOpenExternalUrl(url)
                                }
                            )
                        }
                    }

                    // Recent Workflow Runs
                    item {
                        Text("Recent Workflow Runs", style = MaterialTheme.typography.titleLarge)
                    }

                    if (hubState.workflowRuns.isEmpty()) {
                        item {
                            AstraEmptyState(
                                icon = Icons.Filled.Replay,
                                title = "No Workflow Runs yet",
                                subtitle = "Trigger a workflow above or push a commit to start a CI/CD action run."
                            )
                        }
                    } else {
                        items(hubState.workflowRuns, key = { it.id }) { run ->
                            GitHubWorkflowRunCard(
                                run = run,
                                onManage = { cancel ->
                                    activeParsedRepo?.let { (owner, repo) ->
                                        onManageRun(owner, repo, run.id, cancel)
                                    }
                                },
                                onOpenUrl = { onOpenExternalUrl(run.htmlUrl) }
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun GitHubPullRequestCard(
    pr: GitHubPullRequest,
    onOpenUrl: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#${pr.number} ${pr.title}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (pr.state.equals("open", ignoreCase = true)) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = pr.state.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                text = "${pr.headRef} -> ${pr.baseRef} • by ${pr.author}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpenUrl,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open PR on GitHub")
            }
        }
    }
}

@Composable
private fun GitHubWorkflowCard(
    workflow: GitHubWorkflowInfo,
    branchRef: String,
    onTrigger: () -> Unit,
    onOpenUrl: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(workflow.name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "${workflow.path} • ${workflow.state}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onTrigger,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("github_run_workflow_${workflow.id}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Run ($branchRef)")
                }
                OutlinedButton(
                    onClick = onOpenUrl,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Open")
                }
            }
        }
    }
}

@Composable
private fun GitHubWorkflowRunCard(
    run: GitHubWorkflowRun,
    onManage: (cancel: Boolean) -> Unit,
    onOpenUrl: () -> Unit
) {
    val isInProgress = run.status.equals("in_progress", ignoreCase = true) ||
        run.status.equals("queued", ignoreCase = true)
    val badgeText = run.conclusion.ifBlank { run.status }.uppercase()

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#${run.runNumber} ${run.name}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        run.conclusion.equals("success", ignoreCase = true) -> MaterialTheme.colorScheme.secondaryContainer
                        run.conclusion.equals("failure", ignoreCase = true) -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                text = "Branch: ${run.branch} • Trigger: ${run.event}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onManage(isInProgress) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(
                        imageVector = if (isInProgress) Icons.Filled.Close else Icons.Filled.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isInProgress) "Cancel Run" else "Re-run")
                }
                OutlinedButton(
                    onClick = onOpenUrl,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Run")
                }
            }
        }
    }
}

@Composable
private fun GitHubDownloadItemCard(
    record: GitHubDownloadRecord,
    onCancel: () -> Unit,
    onOpenProject: () -> Unit,
    onSaveToPhone: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val status = record.parsedStatus
    val isActive = status == GitHubDownloadStatus.QUEUED ||
        status == GitHubDownloadStatus.FETCHING_METADATA ||
        status == GitHubDownloadStatus.DOWNLOADING ||
        status == GitHubDownloadStatus.EXTRACTING

    val sizeSummary = buildString {
        val dlMb = String.format("%.2f MB", record.bytesDownloaded / (1024.0 * 1024.0))
        append(dlMb)
        if (record.totalBytes > 0L) {
            append(" / ")
            append(String.format("%.2f MB", record.totalBytes / (1024.0 * 1024.0)))
        }
        if (record.extractedFileCount > 0) {
            append(" • ${record.extractedFileCount} files extracted")
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "${record.fullName} (${record.branchOrTag})",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${record.parsedMode.label} • ${status.label} • $sizeSummary",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isActive) {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel download", tint = MaterialTheme.colorScheme.error)
                    }
                } else {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete record")
                    }
                }
            }

            LinearProgressIndicator(
                progress = { (record.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )

            record.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (status == GitHubDownloadStatus.COMPLETED) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!record.importedProjectId.isNullOrBlank()) {
                        Button(
                            onClick = onOpenProject,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Code")
                        }
                    }
                    if (!record.localFilePath.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = onSaveToPhone,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save to Phone")
                        }
                        OutlinedButton(
                            onClick = onShare,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                }
            }
        }
    }
}
