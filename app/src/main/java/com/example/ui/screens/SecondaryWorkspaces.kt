package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.MemoryItem
import com.example.core.data.MemoryScope
import com.example.core.data.ResearchReport
import com.example.core.data.UiState
import com.example.core.tools.AttachmentReader
import com.example.ui.components.AstraEmptyState
import com.example.ui.components.AstraMarkdownView
import com.example.ui.viewmodel.ImageGenState
import com.example.ui.viewmodel.ResearchLiveState
import kotlinx.coroutines.launch

@Composable
fun ResearchCenterScreen(
    liveState: ResearchLiveState,
    reportsState: UiState<List<ResearchReport>>,
    onBack: () -> Unit,
    onRunResearch: (String) -> Unit,
    onDeleteReport: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var queryOrUrl by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("Research Center", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Live web search, page extraction, date check & citations",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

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
                OutlinedTextField(
                    value = queryOrUrl,
                    onValueChange = { queryOrUrl = it },
                    label = { Text("Search topic or https:// URL") },
                    placeholder = { Text("e.g., Android 16 Credential Manager changes or https://...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("research_query_input")
                )
                Button(
                    onClick = { onRunResearch(queryOrUrl) },
                    enabled = queryOrUrl.isNotBlank() && !liveState.isRunning,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("research_run_button")
                ) {
                    if (liveState.isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(liveState.statusNote.ifBlank { "Researching…" })
                    } else {
                        Icon(Icons.Filled.TravelExplore, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Run Cited Web Research")
                    }
                }
            }
        }

        if (liveState.error != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(liveState.error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(14.dp))
            }
        }

        if (liveState.fetchedSources.isNotEmpty()) {
            Text("Verified Retrieved Sources", style = MaterialTheme.typography.titleMedium)
            liveState.fetchedSources.forEachIndexed { idx, src ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url)))
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("[${idx + 1}] ${src.title}", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(src.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Published: ${src.publishedDate ?: "Not specified"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (liveState.synthesizedMarkdown.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            ) {
                AstraMarkdownView(
                    markdown = liveState.synthesizedMarkdown,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        Text("Saved Research Reports", style = MaterialTheme.typography.titleLarge)
        val reports = (reportsState as? UiState.Success)?.data.orEmpty()
        if (reports.isEmpty()) {
            AstraEmptyState(
                icon = Icons.Filled.TravelExplore,
                title = "No saved reports yet",
                subtitle = "Run a live query or paste any web URL above to extract, compare, and cite sources."
            )
        } else {
            reports.forEach { report ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(report.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onDeleteReport(report.id) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete report")
                            }
                        }
                        Text("${report.sourceUrls.size} cited sources", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        AstraMarkdownView(markdown = report.summary)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun MemoryCenterScreen(
    memoriesState: UiState<List<MemoryItem>>,
    summaryOutput: String?,
    exportText: String,
    onBack: () -> Unit,
    onAddMemory: (MemoryScope, String, String, String) -> Unit,
    onEditMemory: (MemoryItem, String, String, MemoryScope, Boolean, String) -> Unit,
    onToggleApproved: (MemoryItem, Boolean) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onSummarizeMemories: () -> Unit,
    onNotice: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var selectedScope by remember { mutableStateOf<MemoryScope?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<MemoryItem?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(exportText.toByteArray()) }
                onNotice("Exported memories to Markdown.")
            }.onFailure { onNotice(it.localizedMessage ?: "Export failed.") }
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        var tags by remember { mutableStateOf("") }
        var scope by remember { mutableStateOf(MemoryScope.LONG_TERM) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Persistent Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Fact or Preference") }, minLines = 2)
                    OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MemoryScope.entries.forEach { s ->
                            FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(s.label) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAddDialog = false
                        onAddMemory(scope, title, content, tags)
                    },
                    enabled = title.isNotBlank() && content.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    if (editingMemory != null) {
        val target = editingMemory!!
        var title by remember(target.id) { mutableStateOf(target.title) }
        var content by remember(target.id) { mutableStateOf(target.content) }
        var tags by remember(target.id) { mutableStateOf(target.tags.joinToString(", ")) }
        var scope by remember(target.id) { mutableStateOf(target.parsedScope) }
        AlertDialog(
            onDismissRequest = { editingMemory = null },
            title = { Text("Edit Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Fact or Preference") }, minLines = 2)
                    OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MemoryScope.entries.forEach { s ->
                            FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(s.label) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        editingMemory = null
                        onEditMemory(target, title, content, scope, target.approved, tags)
                    },
                    enabled = title.isNotBlank() && content.isNotBlank()
                ) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { editingMemory = null }) { Text("Cancel") } }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Memory Center", style = MaterialTheme.typography.headlineMedium)
                    Text("Long-term, short-term & project knowledge", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add memory")
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search memories or tags…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = selectedScope == null, onClick = { selectedScope = null }, label = { Text("All") })
            MemoryScope.entries.forEach { scope ->
                FilterChip(selected = selectedScope == scope, onClick = { selectedScope = scope }, label = { Text(scope.label) })
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onSummarizeMemories, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Summarize, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Summarize")
            }
            OutlinedButton(onClick = { exportLauncher.launch("zoodo_astra_memories.md") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export")
            }
        }

        if (!summaryOutput.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                AstraMarkdownView(markdown = summaryOutput, modifier = Modifier.padding(14.dp))
            }
        }

        val items = (memoriesState as? UiState.Success)?.data.orEmpty().filter { item ->
            (selectedScope == null || item.parsedScope == selectedScope) &&
                (search.isBlank() || item.title.contains(search, true) || item.content.contains(search, true) || item.tags.any { it.contains(search, true) })
        }

        if (items.isEmpty()) {
            AstraEmptyState(
                icon = Icons.Filled.Memory,
                title = "No memories stored",
                subtitle = "Save user preferences, architecture decisions, or facts so Astra remembers them across conversations."
            )
        } else {
            items.forEach { item ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium)
                                Text(item.parsedScope.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            Switch(checked = item.approved, onCheckedChange = { onToggleApproved(item, it) })
                            IconButton(onClick = { editingMemory = item }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit memory")
                            }
                            IconButton(onClick = { onDeleteMemory(item.id) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete memory")
                            }
                        }
                        Text(item.content, style = MaterialTheme.typography.bodyMedium)
                        if (item.tags.isNotEmpty()) {
                            Text("Tags: ${item.tags.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun ImageStudioScreen(
    imageGenState: ImageGenState,
    onBack: () -> Unit,
    onGenerateImage: (String, Bitmap?) -> Unit,
    onNotice: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var referenceBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                AttachmentReader.loadImage(context, uri)
                    .onSuccess { referenceBitmap = it.bitmap }
                    .onFailure { onNotice(it.localizedMessage ?: "Could not load image") }
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val successState = imageGenState as? ImageGenState.Success
        if (uri != null && successState != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    successState.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                onNotice("Saved generated image.")
            }.onFailure { onNotice(it.localizedMessage ?: "Failed to save image") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("Image Studio", style = MaterialTheme.typography.headlineMedium)
                Text("Gemini Nano Banana 2.1 (Requires Blaze billing)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Image Prompt") },
                    placeholder = { Text("Describe subject, lighting, style, or edit instruction…") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (referenceBitmap == null) "Reference Image" else "Change Ref")
                    }
                    Button(
                        onClick = { onGenerateImage(prompt, referenceBitmap) },
                        enabled = prompt.isNotBlank() && imageGenState !is ImageGenState.Loading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Generate")
                    }
                }
            }
        }

        when (imageGenState) {
            is ImageGenState.Idle -> AstraEmptyState(
                icon = Icons.Filled.AutoAwesome,
                title = "Ready to synthesize",
                subtitle = "Enter a prompt above to generate or edit an image with Gemini Nano Banana 2.1."
            )
            is ImageGenState.Loading -> Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().height(240.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Synthesizing image (may take 30–60s)…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            is ImageGenState.Error -> Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = imageGenState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp)
                )
            }
            is ImageGenState.Success -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(
                    bitmap = imageGenState.bitmap.asImageBitmap(),
                    contentDescription = imageGenState.prompt,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                )
                Button(
                    onClick = { saveLauncher.launch("astra_image_${System.currentTimeMillis()}.png") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save PNG Image")
                }
            }
        }
    }
}
