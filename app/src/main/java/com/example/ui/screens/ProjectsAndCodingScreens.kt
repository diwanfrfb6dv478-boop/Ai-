package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.data.CodeFile
import com.example.core.data.ProjectStack
import com.example.core.data.ProjectWorkspace
import com.example.core.data.UiState
import com.example.ui.components.AstraEmptyState
import com.example.ui.components.AstraMarkdownView
import com.example.ui.components.SyntaxHighlightedCodeCard
import com.example.ui.theme.JetBrainsMonoFontFamily

val SUPPORTED_CODE_LANGUAGES = listOf(
    "Python",
    "JavaScript",
    "TypeScript",
    "Kotlin",
    "Java",
    "Luau",
    "C#",
    "HTML",
    "CSS",
    "GDScript"
)

@Composable
fun ProjectsScreen(
    projectsState: UiState<List<ProjectWorkspace>>,
    onCreateProject: (name: String, description: String, instructions: String, stack: ProjectStack) -> Unit,
    onUpdateProgress: (projectId: String, progress: Long) -> Unit,
    onDeleteProject: (String) -> Unit,
    onOpenProjectChat: (String) -> Unit,
    onOpenCodingWorkspace: (String) -> Unit,
    onOpenGitHubHub: () -> Unit = {}
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    if (showCreateDialog) {
        CreateProjectDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, desc, inst, stack ->
                showCreateDialog = false
                onCreateProject(name, desc, inst, stack)
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Projects", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Persistent instructions, files, memory, and code workspaces",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenGitHubHub,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("projects_github_button")
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("GitHub")
                        }
                        Button(
                            onClick = { showCreateDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("projects_create_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("New")
                        }
                    }
                }
            }

            when (projectsState) {
                is UiState.Loading -> item {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                is UiState.Error -> item {
                    Text(projectsState.message, color = MaterialTheme.colorScheme.error)
                }

                is UiState.Success -> {
                    if (projectsState.data.isEmpty()) {
                        item {
                            AstraEmptyState(
                                icon = Icons.Filled.FolderSpecial,
                                title = "No projects created yet",
                                subtitle = "Create a project for Android, Web, Roblox Luau, Python, or Game dev to store code files and custom AI instructions."
                            )
                        }
                    } else {
                        items(projectsState.data, key = { it.id }) { project ->
                            ProjectCard(
                                project = project,
                                onUpdateProgress = { onUpdateProgress(project.id, it) },
                                onOpenCode = { onOpenCodingWorkspace(project.id) },
                                onOpenChat = { onOpenProjectChat(project.id) },
                                onDelete = { onDeleteProject(project.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(
    project: ProjectWorkspace,
    onUpdateProgress: (Long) -> Unit,
    onOpenCode: () -> Unit,
    onOpenChat: () -> Unit,
    onDelete: () -> Unit
) {
    var sliderVal by remember(project.progressPercent) { mutableFloatStateOf(project.progressPercent.toFloat()) }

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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(project.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = project.parsedStack.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete project")
                }
            }

            if (project.description.isNotBlank()) {
                Text(
                    text = project.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (project.instructions.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Instructions: ${project.instructions}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Progress", style = MaterialTheme.typography.labelMedium)
                    Text("${sliderVal.toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                }
                LinearProgressIndicator(
                    progress = { (sliderVal / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                )
                Slider(
                    value = sliderVal,
                    onValueChange = { sliderVal = it },
                    onValueChangeFinished = { onUpdateProgress(sliderVal.toLong()) },
                    valueRange = 0f..100f
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenCode,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Code Studio")
                }
                OutlinedButton(
                    onClick = onOpenChat,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Project Chat")
                }
            }
        }
    }
}

@Composable
private fun CreateProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, ProjectStack) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var stack by remember { mutableStateOf(ProjectStack.ANDROID) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Project Workspace") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Project Instructions") },
                    placeholder = { Text("Coding conventions, architecture rules…") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Target Stack", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProjectStack.entries.forEach { option ->
                        FilterChip(
                            selected = stack == option,
                            onClick = { stack = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, description, instructions, stack) },
                enabled = name.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CodingWorkspaceScreen(
    project: ProjectWorkspace?,
    filesState: UiState<List<CodeFile>>,
    assistantBusy: Boolean,
    assistantOutput: String?,
    onBack: () -> Unit,
    onSaveFile: (fileId: String?, fileName: String, language: String, content: String) -> Unit,
    onCreateProjectAndSave: (projectName: String, stack: ProjectStack, fileName: String, language: String, content: String) -> Unit,
    onDeleteFile: (fileId: String) -> Unit,
    onRunCodingAction: (action: String, language: String, fileName: String, code: String, instruction: String) -> Unit,
    onPushToGitHub: (projectName: String, fileName: String, content: String, goToActions: Boolean) -> Unit = { _, _, _, _ -> },
    onNotice: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val files = (filesState as? UiState.Success)?.data.orEmpty()
    var activeFileId by remember(project?.id) { mutableStateOf<String?>(null) }
    var fileName by remember(project?.id) { mutableStateOf(project?.parsedStack?.defaultFileName ?: "main.kt") }
    var language by remember(project?.id) { mutableStateOf(project?.parsedStack?.defaultLanguage ?: "Kotlin") }
    var codeText by remember(project?.id) { mutableStateOf("// Write or generate code here\n") }
    var aiInstruction by remember { mutableStateOf("") }
    var previewHighlight by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showSaveNewProjectDialog by remember { mutableStateOf(false) }

    LaunchedEffect(project?.id, files) {
        if (files.isNotEmpty() && (activeFileId == null || files.none { it.id == activeFileId })) {
            val first = files.first()
            activeFileId = first.id
            fileName = first.fileName
            language = first.language
            codeText = first.content
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(codeText.toByteArray())
                }
                onNotice("Exported $fileName successfully.")
            }.onFailure {
                onNotice(it.localizedMessage ?: "Export failed.")
            }
        }
    }

    if (showNewFileDialog && project != null) {
        var newName by remember { mutableStateOf("") }
        var newLang by remember { mutableStateOf(language) }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("New Source File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("File Name (e.g. script.luau, app.py)") },
                        singleLine = true
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SUPPORTED_CODE_LANGUAGES.forEach { lang ->
                            FilterChip(selected = newLang == lang, onClick = { newLang = lang }, label = { Text(lang) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNewFileDialog = false
                        activeFileId = null
                        fileName = newName.trim()
                        language = newLang
                        codeText = "// $fileName ($language)\n"
                        onSaveFile(null, fileName, language, codeText)
                    },
                    enabled = newName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") } }
        )
    }

    if (showSaveNewProjectDialog) {
        var projName by remember { mutableStateOf("Astra Code Project") }
        AlertDialog(
            onDismissRequest = { showSaveNewProjectDialog = false },
            title = { Text("Save to New Project") },
            text = {
                OutlinedTextField(
                    value = projName,
                    onValueChange = { projName = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveNewProjectDialog = false
                        val inferredStack = when (language) {
                            "Luau" -> ProjectStack.ROBLOX
                            "GDScript", "C#" -> ProjectStack.GAME
                            "Python" -> ProjectStack.PYTHON
                            "HTML", "CSS", "JavaScript", "TypeScript" -> ProjectStack.WEB
                            "Kotlin", "Java" -> ProjectStack.ANDROID
                            else -> ProjectStack.GENERAL
                        }
                        onCreateProjectAndSave(projName, inferredStack, fileName, language, codeText)
                    },
                    enabled = projName.isNotBlank()
                ) { Text("Create & Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveNewProjectDialog = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(
                        text = project?.name ?: "Coding Workspace",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "${project?.parsedStack?.label ?: "Multi-Language Studio"} • $fileName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Row {
                IconButton(onClick = { previewHighlight = !previewHighlight }) {
                    Icon(Icons.Filled.Visibility, contentDescription = "Toggle syntax preview")
                }
                IconButton(onClick = { exportLauncher.launch(fileName) }) {
                    Icon(Icons.Filled.Download, contentDescription = "Export file")
                }
                IconButton(
                    onClick = {
                        if (project != null) {
                            onSaveFile(activeFileId, fileName, language, codeText)
                            onNotice("Saved $fileName")
                        } else {
                            showSaveNewProjectDialog = true
                        }
                    }
                ) {
                    Icon(Icons.Filled.Save, contentDescription = "Save file", tint = MaterialTheme.colorScheme.secondary)
                }
            }
        }

        // File Explorer Strip
        if (project != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                files.forEach { file ->
                    FilterChip(
                        selected = file.id == activeFileId,
                        onClick = {
                            activeFileId = file.id
                            fileName = file.fileName
                            language = file.language
                            codeText = file.content
                        },
                        label = { Text(file.fileName) },
                        trailingIcon = if (files.size > 1) {
                            {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete file",
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeleteFile(file.id) }
                                )
                            }
                        } else null
                    )
                }
                OutlinedButton(onClick = { showNewFileDialog = true }, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("File")
                }
            }
        }

        // Language Picker & GitHub Push / Actions Shortcuts
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                OutlinedButton(
                    onClick = { showLangMenu = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Language: $language")
                }
                DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                    SUPPORTED_CODE_LANGUAGES.forEach { lang ->
                        DropdownMenuItem(
                            text = { Text(lang) },
                            onClick = {
                                language = lang
                                showLangMenu = false
                            }
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onPushToGitHub(project?.name.orEmpty(), fileName, codeText, false)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("coding_push_github_pr_button")
            ) {
                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Push / PR")
            }

            OutlinedButton(
                onClick = {
                    onPushToGitHub(project?.name.orEmpty(), fileName, codeText, true)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("coding_push_github_actions_button")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Actions")
            }
        }

        // Code Editor or Syntax Highlighted View
        if (previewHighlight) {
            SyntaxHighlightedCodeCard(language = language, code = codeText)
        } else {
            OutlinedTextField(
                value = codeText,
                onValueChange = { codeText = it },
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                ),
                minLines = 10,
                maxLines = 18,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("code_editor_input")
            )
        }

        // AI Coding Assistant Bar
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Coding Agent Tools", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = aiInstruction,
                    onValueChange = { aiInstruction = it },
                    placeholder = { Text("Describe feature to generate, bug to fix, or test suite…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onRunCodingAction("Generate Code", language, fileName, codeText, aiInstruction.ifBlank { "Improve and complete this $language file." })
                        },
                        enabled = !assistantBusy
                    ) {
                        Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Generate")
                    }
                    OutlinedButton(
                        onClick = {
                            onRunCodingAction("Debug & Fix Errors", language, fileName, codeText, aiInstruction.ifBlank { "Find bugs, edge cases, and provide fixed code." })
                        },
                        enabled = !assistantBusy
                    ) {
                        Icon(Icons.Filled.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Debug")
                    }
                    OutlinedButton(
                        onClick = {
                            onRunCodingAction("Explain Architecture", language, fileName, codeText, aiInstruction.ifBlank { "Explain how this code works line by line." })
                        },
                        enabled = !assistantBusy
                    ) {
                        Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Explain")
                    }
                    OutlinedButton(
                        onClick = {
                            onRunCodingAction("Write Unit Tests", language, fileName, codeText, aiInstruction.ifBlank { "Generate thorough unit tests for this code." })
                        },
                        enabled = !assistantBusy
                    ) {
                        Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tests")
                    }
                }

                if (assistantBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Analyzing $language code…", style = MaterialTheme.typography.bodySmall)
                    }
                }

                if (!assistantOutput.isNullOrBlank()) {
                    val extractedCode = remember(assistantOutput) {
                        val regex = Regex("""```[a-zA-Z0-9_#+\-]*\s*\n([\s\S]*?)```""")
                        regex.find(assistantOutput)?.groupValues?.getOrNull(1)?.trimEnd()
                    }
                    if (!extractedCode.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = {
                                codeText = extractedCode
                                onNotice("Applied generated code to $fileName")
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Apply Code to Editor")
                        }
                    }
                    AstraMarkdownView(markdown = assistantOutput)
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}
