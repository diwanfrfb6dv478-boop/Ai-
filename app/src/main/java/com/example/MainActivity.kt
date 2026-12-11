package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.ai.ModelRegistry
import com.example.core.data.AstraPreferencesStore
import com.example.core.data.UiState
import com.example.core.security.configureAppCheck
import com.example.core.tools.AstraTextToSpeech
import com.example.ui.screens.AgentsScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.CodingWorkspaceScreen
import com.example.ui.screens.GitHubHubScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImageStudioScreen
import com.example.ui.screens.MemoryCenterScreen
import com.example.ui.screens.PhonePilotScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.ResearchCenterScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ZoodoAstraTheme
import com.example.ui.viewmodel.AstraWorkspaceViewModel
import com.example.ui.viewmodel.GitHubHubTab
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

object AstraRoutes {
    const val HOME = "home"
    const val CHATS = "chats"
    const val AGENTS = "agents"
    const val PROJECTS = "projects"
    const val SETTINGS = "settings"
    const val RESEARCH = "research_center"
    const val CODING = "coding_workspace"
    const val MEMORY = "memory_center"
    const val IMAGE_STUDIO = "image_studio"
    const val PHONE_PILOT = "phone_pilot"
    const val GITHUB_HUB = "github_hub"
}

private data class BottomTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val PRIMARY_TABS = listOf(
    BottomTab(AstraRoutes.HOME, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    BottomTab(AstraRoutes.CHATS, R.string.nav_chats, Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    BottomTab(AstraRoutes.AGENTS, R.string.nav_agents, Icons.Filled.Psychology, Icons.Outlined.Psychology),
    BottomTab(AstraRoutes.PROJECTS, R.string.nav_projects, Icons.Filled.FolderSpecial, Icons.Outlined.FolderSpecial),
    BottomTab(AstraRoutes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI, ViewModel, or Firebase call
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val prefsStore = remember(context) { AstraPreferencesStore(context.applicationContext) }
            val settings by prefsStore.settingsFlow.collectAsStateWithLifecycle(
                initialValue = com.example.core.data.AstraUserSettings()
            )

            ZoodoAstraTheme(themeMode = settings.themeMode) {
                AstraWorkspaceShell(prefsStore = prefsStore)
            }
        }
    }
}

@Composable
private fun AstraWorkspaceShell(prefsStore: AstraPreferencesStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val viewModel: AstraWorkspaceViewModel = viewModel(
        factory = AstraWorkspaceViewModel.provideFactory(
            context = context,
            prefsStore = prefsStore
        )
    )

    val tts = remember(context) { AstraTextToSpeech(context) }
    DisposableEffect(tts) {
        onDispose { tts.shutdown() }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val activeProjectId by viewModel.activeProjectId.collectAsStateWithLifecycle()
    val projectFilesState by viewModel.activeProjectFilesState.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val researchReportsState by viewModel.researchReportsState.collectAsStateWithLifecycle()
    val researchLiveState by viewModel.researchLiveState.collectAsStateWithLifecycle()
    val usageState by viewModel.usageRecordsState.collectAsStateWithLifecycle()
    val imageGenState by viewModel.imageGenState.collectAsStateWithLifecycle()
    val providerHealth by viewModel.providerHealth.collectAsStateWithLifecycle()
    val isCheckingHealth by viewModel.isCheckingHealth.collectAsStateWithLifecycle()
    val codingBusy by viewModel.codingAssistantBusy.collectAsStateWithLifecycle()
    val codingOutput by viewModel.codingAssistantOutput.collectAsStateWithLifecycle()
    val memorySummary by viewModel.memorySummaryOutput.collectAsStateWithLifecycle()
    val transientBanner by viewModel.transientBanner.collectAsStateWithLifecycle()
    val phonePilotState by viewModel.phonePilotState.collectAsStateWithLifecycle()
    val gitHubSearchState by viewModel.gitHubSearchState.collectAsStateWithLifecycle()
    val gitHubDownloadsState by viewModel.gitHubDownloadsState.collectAsStateWithLifecycle()
    var pendingPhoneGoalHint by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.speakTextEvents.collect { replyText ->
            tts.speak(replyText)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(transientBanner) {
        val msg = transientBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val availableModels = remember(settings) {
        ModelRegistry.allAvailableModels(
            openAiConfigured = settings.isOpenAiConfigured,
            openAiModelId = settings.openAiModelName,
            anthropicConfigured = settings.isAnthropicConfigured,
            anthropicModelId = settings.anthropicModelName
        )
    }

    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
    val activeProject = projects.firstOrNull()

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val showPrimaryBar = currentRoute in PRIMARY_TABS.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showPrimaryBar && !useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        PRIMARY_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            val label = stringResource(tab.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showPrimaryBar && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        PRIMARY_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            val label = stringResource(tab.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = AstraRoutes.HOME
                    ) {
                        composable(AstraRoutes.HOME) {
                            HomeScreen(
                                conversationsState = conversationsState,
                                projectsState = projectsState,
                                tasksState = tasksState,
                                pendingAttachment = chatState.pendingAttachment,
                                onAttachLoaded = { attachment ->
                                    viewModel.setPendingAttachment(attachment)
                                },
                                onQuickAnalyzeFile = { attachment ->
                                    viewModel.openConversation(null)
                                    viewModel.setPendingAttachment(attachment)
                                    viewModel.sendChatMessage("Analyze the attached document (${attachment.fileName}) and summarize key findings.")
                                    navigateTopTab(AstraRoutes.CHATS)
                                },
                                onSendPrompt = { prompt ->
                                    viewModel.openConversation(null)
                                    viewModel.sendChatMessage(prompt)
                                    navigateTopTab(AstraRoutes.CHATS)
                                },
                                onNewChat = {
                                    viewModel.startNewConversation {
                                        navigateTopTab(AstraRoutes.CHATS)
                                    }
                                },
                                onOpenChat = { convId ->
                                    viewModel.openConversation(convId)
                                    navigateTopTab(AstraRoutes.CHATS)
                                },
                                onOpenSettings = { navigateTopTab(AstraRoutes.SETTINGS) },
                                onOpenResearch = { navController.navigate(AstraRoutes.RESEARCH) },
                                onOpenCodeWorkspace = {
                                    activeProject?.let { viewModel.selectActiveProject(it.id) }
                                    navController.navigate(AstraRoutes.CODING)
                                },
                                onOpenImageStudio = { navController.navigate(AstraRoutes.IMAGE_STUDIO) },
                                onOpenProjects = { navigateTopTab(AstraRoutes.PROJECTS) },
                                onOpenProjectCoding = { projId ->
                                    viewModel.selectActiveProject(projId)
                                    navController.navigate(AstraRoutes.CODING)
                                },
                                onOpenAgents = { navigateTopTab(AstraRoutes.AGENTS) },
                                onOpenPhonePilot = { initialGoal ->
                                    if (initialGoal.isNotBlank()) pendingPhoneGoalHint = initialGoal
                                    navController.navigate(AstraRoutes.PHONE_PILOT)
                                },
                                onOpenGitHubHub = { initialQuery ->
                                    if (initialQuery.isNotBlank()) viewModel.searchGitHub(initialQuery)
                                    navController.navigate(AstraRoutes.GITHUB_HUB)
                                },
                                onErrorNotice = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(AstraRoutes.CHATS) {
                            ChatsScreen(
                                conversationsState = conversationsState,
                                messagesState = messagesState,
                                chatState = chatState,
                                availableModels = availableModels,
                                onOpenConversation = viewModel::openConversation,
                                onCreateNewConversation = { viewModel.startNewConversation() },
                                onDeleteConversation = viewModel::deleteConversation,
                                onSendMessage = { viewModel.sendChatMessage(it) },
                                onStopGeneration = viewModel::stopChatGeneration,
                                onRegenerate = viewModel::regenerateLastReply,
                                onEditMessage = viewModel::editUserMessageAndResend,
                                onSelectModel = viewModel::selectModel,
                                onAttachLoaded = viewModel::setPendingAttachment,
                                onSpeakText = { tts.speak(it) },
                                onErrorNotice = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(AstraRoutes.AGENTS) {
                            AgentsScreen(
                                tasksState = tasksState,
                                onLaunchTask = { name, desc, agent, approval ->
                                    viewModel.launchAgentTask(name, desc, agent, approval)
                                },
                                onApproveTask = viewModel::approveAndExecuteTask,
                                onStopTask = viewModel::stopAgentTask,
                                onDeleteTask = viewModel::deleteAgentTask,
                                onOpenPhonePilot = { initialGoal ->
                                    if (initialGoal.isNotBlank()) pendingPhoneGoalHint = initialGoal
                                    navController.navigate(AstraRoutes.PHONE_PILOT)
                                }
                            )
                        }

                        composable(AstraRoutes.PROJECTS) {
                            ProjectsScreen(
                                projectsState = projectsState,
                                onCreateProject = { name, desc, inst, stack ->
                                    viewModel.createProject(name, desc, inst, stack)
                                },
                                onUpdateProgress = { projId, prog ->
                                    viewModel.updateProjectProgress(projId, prog)
                                },
                                onDeleteProject = viewModel::deleteProject,
                                onOpenProjectChat = { projId ->
                                    viewModel.startNewConversation(projectId = projId) {
                                        navigateTopTab(AstraRoutes.CHATS)
                                    }
                                },
                                onOpenCodingWorkspace = { projId ->
                                    viewModel.selectActiveProject(projId)
                                    navController.navigate(AstraRoutes.CODING)
                                },
                                onOpenGitHubHub = {
                                    navController.navigate(AstraRoutes.GITHUB_HUB)
                                }
                            )
                        }

                        composable(AstraRoutes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                availableModels = availableModels,
                                providerHealth = providerHealth,
                                isCheckingHealth = isCheckingHealth,
                                usageState = usageState,
                                projectsState = projectsState,
                                onThemeChange = viewModel::updateThemeMode,
                                onRefreshHealth = viewModel::refreshProviderHealth,
                                onSaveOpenAi = viewModel::saveOpenAiProvider,
                                onSaveAnthropic = viewModel::saveAnthropicProvider,
                                onUpdateDefaultModel = viewModel::updateDefaultModel,
                                onUpdateFreeTierRouting = viewModel::updateFreeTierRouting,
                                onUpdateLimits = viewModel::updateBudgetLimits,
                                onUpdatePrivacy = viewModel::updatePrivacyToggles,
                                onClearThirdPartyKeys = viewModel::clearThirdPartyKeys,
                                onClearAllMemories = viewModel::clearAllMemories,
                                onOpenMemoryCenter = { navController.navigate(AstraRoutes.MEMORY) },
                                onOpenResearchCenter = { navController.navigate(AstraRoutes.RESEARCH) },
                                onOpenCodingWorkspace = {
                                    activeProject?.let { viewModel.selectActiveProject(it.id) }
                                    navController.navigate(AstraRoutes.CODING)
                                },
                                onOpenImageStudio = { navController.navigate(AstraRoutes.IMAGE_STUDIO) },
                                onOpenPhonePilot = { navController.navigate(AstraRoutes.PHONE_PILOT) },
                                onOpenGitHubHub = { navController.navigate(AstraRoutes.GITHUB_HUB) },
                                onOpenProjectFiles = { projId ->
                                    viewModel.selectActiveProject(projId)
                                    navController.navigate(AstraRoutes.CODING)
                                },
                                onAnalyzeExternalFile = { attachment ->
                                    viewModel.openConversation(null)
                                    viewModel.setPendingAttachment(attachment)
                                    viewModel.sendChatMessage("Analyze the attached document (${attachment.fileName}) and summarize key findings.")
                                    navigateTopTab(AstraRoutes.CHATS)
                                },
                                onErrorNotice = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(AstraRoutes.RESEARCH) {
                            ResearchCenterScreen(
                                liveState = researchLiveState,
                                reportsState = researchReportsState,
                                onBack = { navController.popBackStack() },
                                onRunResearch = { viewModel.runWebResearch(it) },
                                onDeleteReport = viewModel::deleteResearchReport
                            )
                        }

                        composable(AstraRoutes.CODING) {
                            val selectedProj = projects.firstOrNull { it.id == activeProjectId }
                                ?: projects.firstOrNull()
                            LaunchedEffect(selectedProj?.id, activeProjectId) {
                                if (selectedProj != null && activeProjectId != selectedProj.id) {
                                    viewModel.selectActiveProject(selectedProj.id)
                                }
                            }
                            CodingWorkspaceScreen(
                                project = selectedProj,
                                filesState = projectFilesState,
                                assistantBusy = codingBusy,
                                assistantOutput = codingOutput,
                                onBack = { navController.popBackStack() },
                                onSaveFile = { fileId, name, lang, content ->
                                    val targetId = selectedProj?.id ?: return@CodingWorkspaceScreen
                                    viewModel.saveCodeFile(targetId, fileId, name, lang, content)
                                },
                                onCreateProjectAndSave = { projName, stack, fName, lang, content ->
                                    viewModel.createProjectAndSaveCode(projName, stack, fName, lang, content)
                                },
                                onDeleteFile = { fileId ->
                                    viewModel.deleteCodeFile(fileId)
                                },
                                onRunCodingAction = viewModel::runCodingAction,
                                onPushToGitHub = { projectName, fName, content, goToActions ->
                                    viewModel.preparePushFromCodingWorkspace(
                                        projectName = projectName,
                                        filePath = fName,
                                        fileContent = content,
                                        targetTab = if (goToActions) GitHubHubTab.ACTIONS else GitHubHubTab.REQUESTS
                                    )
                                    navController.navigate(AstraRoutes.GITHUB_HUB)
                                },
                                onNotice = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(AstraRoutes.MEMORY) {
                            MemoryCenterScreen(
                                memoriesState = memoriesState,
                                summaryOutput = memorySummary,
                                exportText = viewModel.buildMemoryExportText(),
                                onBack = { navController.popBackStack() },
                                onAddMemory = { sc, title, content, tags ->
                                    viewModel.addMemory(sc, title, content, null, tags)
                                },
                                onEditMemory = { item, title, content, scope, approved, tagsRaw ->
                                    viewModel.updateMemory(item, title, content, scope, approved, tagsRaw)
                                },
                                onToggleApproved = { item, approved ->
                                    viewModel.updateMemory(item, item.title, item.content, item.parsedScope, approved)
                                },
                                onDeleteMemory = viewModel::deleteMemory,
                                onSummarizeMemories = viewModel::summarizeAllMemories,
                                onNotice = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(AstraRoutes.IMAGE_STUDIO) {
                            ImageStudioScreen(
                                imageGenState = imageGenState,
                                onBack = { navController.popBackStack() },
                                onGenerateImage = viewModel::generateStudioImage,
                                onNotice = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(AstraRoutes.PHONE_PILOT) {
                            PhonePilotScreen(
                                uiState = phonePilotState,
                                initialGoalHint = pendingPhoneGoalHint,
                                onClearInitialHint = { pendingPhoneGoalHint = "" },
                                onBack = { navController.popBackStack() },
                                onRefreshStatus = viewModel::refreshPhonePilotStatus,
                                onOpenAccessibilitySetup = viewModel::openAccessibilitySetup,
                                onStartAutomation = viewModel::startPhoneAutomation,
                                onStopAutomation = viewModel::stopPhoneAutomation,
                                onApprovePendingStep = viewModel::approvePendingPhoneStep,
                                onSkipPendingStep = viewModel::skipPendingPhoneStep,
                                onLaunchInstalledApp = viewModel::launchInstalledApp,
                                onSearchPlayStore = viewModel::searchPlayStoreForApp,
                                onSearchWeb = viewModel::searchWebForQuery,
                                onGenerate3dObjOnly = viewModel::generateStandalone3dObj,
                                onOpenObjIn3dApp = viewModel::openObjInExternalApp
                            )
                        }

                        composable(AstraRoutes.GITHUB_HUB) {
                            GitHubHubScreen(
                                hubState = gitHubSearchState,
                                downloadsState = gitHubDownloadsState,
                                settings = settings,
                                onBack = { navController.popBackStack() },
                                onSelectTab = viewModel::setGitHubHubTab,
                                onSearch = viewModel::searchGitHub,
                                onSelectRepo = viewModel::selectGitHubRepo,
                                onUpdateConfig = viewModel::updateGitHubDownloadConfig,
                                onSaveProcessSettings = viewModel::saveGitHubProcessSettings,
                                onClearToken = viewModel::clearGitHubToken,
                                onStartDownload = viewModel::startGitHubDownloadProcess,
                                onCancelDownload = viewModel::cancelGitHubDownload,
                                onDeleteDownload = viewModel::deleteGitHubDownload,
                                onExportToUri = viewModel::exportGitHubDownloadToUri,
                                onShareDownload = viewModel::shareGitHubDownload,
                                onOpenImportedProject = { projId ->
                                    viewModel.selectActiveProject(projId)
                                    navController.navigate(AstraRoutes.CODING)
                                },
                                onRefreshRequestsAndActions = viewModel::refreshRepoRequestsAndActions,
                                onPushAndOptionalPr = viewModel::pushToRepoAndOptionalPr,
                                onCreatePrOnly = viewModel::createPullRequestOnly,
                                onTriggerWorkflow = viewModel::triggerGitHubWorkflow,
                                onManageRun = viewModel::rerunOrCancelGitHubRun,
                                onOpenExternalUrl = viewModel::openExternalGitHubUrl
                            )
                        }
                    }
                }
            }
        }
    }
}
