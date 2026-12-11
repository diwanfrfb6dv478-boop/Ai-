package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsAccessibility
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.device.GeneratedObjMesh
import com.example.core.device.Vec3f
import com.example.ui.viewmodel.PhonePilotPhase
import com.example.ui.viewmodel.PhonePilotUiState
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PhonePilotScreen(
    uiState: PhonePilotUiState,
    initialGoalHint: String,
    onClearInitialHint: () -> Unit,
    onBack: () -> Unit,
    onRefreshStatus: (String) -> Unit,
    onOpenAccessibilitySetup: () -> Unit,
    onStartAutomation: (
        goal: String,
        searchWebFirst: Boolean,
        requireStepApproval: Boolean,
        generate3dObjCompanion: Boolean
    ) -> Unit,
    onStopAutomation: () -> Unit,
    onApprovePendingStep: () -> Unit,
    onSkipPendingStep: () -> Unit,
    onLaunchInstalledApp: (String) -> Unit,
    onSearchPlayStore: (String) -> Unit,
    onSearchWeb: (String) -> Unit,
    onGenerate3dObjOnly: (String) -> Unit,
    onOpenObjIn3dApp: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var goalInput by remember {
        mutableStateOf(
            initialGoalHint.ifBlank {
                uiState.goalText.ifBlank {
                    "Search for Prisma 3D, open it, start a new project, and create a 3D model"
                }
            }
        )
    }
    var searchWebFirst by remember { mutableStateOf(uiState.searchWebGuideFirst) }
    var requireStepApproval by remember { mutableStateOf(uiState.requireStepApproval) }
    var generate3dObjCompanion by remember { mutableStateOf(uiState.generate3dObjCompanion) }
    var appSearchInput by remember { mutableStateOf("Prisma 3D") }

    LaunchedEffect(initialGoalHint) {
        if (initialGoalHint.isNotBlank()) {
            goalInput = initialGoalHint
            onClearInitialHint()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshStatus(appSearchInput)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onRefreshStatus(appSearchInput)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onStartAutomation(goalInput, searchWebFirst, requireStepApproval, generate3dObjCompanion)
    }

    val isBusy = uiState.phase == PhonePilotPhase.RESEARCHING ||
        uiState.phase == PhonePilotPhase.LAUNCHING_APP ||
        uiState.phase == PhonePilotPhase.OBSERVING_AND_EXECUTING ||
        uiState.phase == PhonePilotPhase.WAITING_STEP_APPROVAL

    fun triggerAutomation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        onStartAutomation(goalInput, searchWebFirst, requireStepApproval, generate3dObjCompanion)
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
                        IconButton(onClick = onBack, modifier = Modifier.testTag("phone_pilot_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Column {
                            Text("Phone Pilot", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                text = "Search apps, read live UI & execute multi-step device workflows",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { onRefreshStatus(appSearchInput) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh device status")
                    }
                }
            }

            // Accessibility Service Status Banner
            item {
                val connected = uiState.accessibilityConnected
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (connected) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (connected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            RoundedCornerShape(20.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (connected) Icons.Filled.CheckCircle else Icons.Filled.SettingsAccessibility,
                                contentDescription = null,
                                tint = if (connected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (connected) {
                                        "Phone Control Active"
                                    } else {
                                        "Enable Accessibility Phone Control"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (connected) {
                                        "Astra can read screen UI trees, capture vision snapshots, tap buttons, swipe 3D viewports, and type across apps."
                                    } else {
                                        "Turn on 'ZOODO ASTRA Phone Pilot' in Android Accessibility Settings so Astra can tap & complete tasks inside apps like Prisma 3D."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (!connected) {
                            Button(
                                onClick = onOpenAccessibilitySetup,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("phone_enable_accessibility_button")
                            ) {
                                Icon(Icons.Filled.SettingsAccessibility, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Accessibility Settings")
                            }
                        }
                    }
                }
            }

            // Goal Composer & Presets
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Phone Task & Process Goal", style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val presets = listOf(
                                "Prisma 3D Car" to "Search for Prisma 3D, open it, start a new project, and make a 3D sports car model",
                                "Prisma 3D Sword" to "Open Prisma 3D and create a stylized 3D sword model with extruded blade and hilt",
                                "Search & Open App" to "Search for Prisma 3D on this phone or Play Store and open it",
                                "Low-Poly Robot 3D" to "Create a 3D robot model in Prisma 3D and export a .obj mesh"
                            )
                            presets.forEach { (label, prompt) ->
                                FilterChip(
                                    selected = goalInput == prompt,
                                    onClick = { goalInput = prompt },
                                    label = { Text(label) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = goalInput,
                            onValueChange = { goalInput = it },
                            label = { Text("What should Astra do on your phone?") },
                            placeholder = { Text("e.g., Make a 3D car model in Prisma 3D") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("phone_goal_input")
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ToggleSettingRow(
                                title = "Search web workflow guide first",
                                subtitle = "Looks up real UI steps before operating the target app",
                                checked = searchWebFirst,
                                onCheckedChange = { searchWebFirst = it }
                            )
                            ToggleSettingRow(
                                title = "Build companion .OBJ 3D mesh for Prisma 3D",
                                subtitle = "Generates a real importable 3D geometry file & preview",
                                checked = generate3dObjCompanion,
                                onCheckedChange = { generate3dObjCompanion = it }
                            )
                            ToggleSettingRow(
                                title = "Step-by-step approval gate",
                                subtitle = "Pause before each phone tap or swipe for confirmation",
                                checked = requireStepApproval,
                                onCheckedChange = { requireStepApproval = it }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { triggerAutomation() },
                                enabled = goalInput.isNotBlank() && !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("phone_run_button")
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isBusy) "Running…" else "Run Phone Agent")
                            }

                            if (isBusy) {
                                OutlinedButton(
                                    onClick = onStopAutomation,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("phone_stop_button")
                                ) {
                                    Icon(Icons.Filled.Stop, contentDescription = "Stop")
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop")
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { onGenerate3dObjOnly(goalInput) },
                            enabled = goalInput.isNotBlank() && !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("phone_generate_obj_button")
                        ) {
                            Icon(Icons.Filled.ViewInAr, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generate .OBJ 3D Model File Directly")
                        }
                    }
                }
            }

            // Live Pending Approval Gate (when Step-by-Step Approval is ON)
            if (uiState.phase == PhonePilotPhase.WAITING_STEP_APPROVAL && uiState.pendingAction != null) {
                val pending = uiState.pendingAction
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Approve Step ${uiState.currentStep}: ${pending.actionType.name}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = pending.reason,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onApprovePendingStep,
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Execute Step")
                                }
                                OutlinedButton(
                                    onClick = onSkipPendingStep,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop")
                                }
                            }
                        }
                    }
                }
            }

            // Live Progress & Execution Logs
            if (uiState.phase != PhonePilotPhase.IDLE || uiState.logs.isNotEmpty() || uiState.errorMessage != null) {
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
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Execution Status: ${uiState.phase.name.replace('_', ' ')}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "${uiState.progressPercent}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            LinearProgressIndicator(
                                progress = { (uiState.progressPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape)
                            )

                            if (uiState.activePackage.isNotBlank()) {
                                Text(
                                    text = "Active window: ${uiState.activePackage} • Step ${uiState.currentStep}/${uiState.maxSteps}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            uiState.errorMessage?.let { err ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Filled.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }

                            uiState.summaryMessage?.let { summary ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }

                            if (uiState.plannedSteps.isNotEmpty()) {
                                Text("Planned Process", style = MaterialTheme.typography.labelLarge)
                                uiState.plannedSteps.forEachIndexed { idx, step ->
                                    Text(
                                        text = "${idx + 1}. $step",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (uiState.logs.isNotEmpty()) {
                                Text("Live Device & Action Log", style = MaterialTheme.typography.labelLarge)
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        uiState.logs.takeLast(12).forEach { entry ->
                                            Text(
                                                text = "• $entry",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Interactive 3D .OBJ Wireframe Preview + Export Card
            uiState.generatedObjMesh?.let { mesh ->
                item {
                    Generated3dObjCard(
                        mesh = mesh,
                        onOpenIn3dApp = { onOpenObjIn3dApp(mesh.absolutePath) }
                    )
                }
            }

            // Installed App Search & Store Discovery Card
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
                        Text("Search Apps on Phone & Store", style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = appSearchInput,
                                onValueChange = {
                                    appSearchInput = it
                                    onRefreshStatus(it)
                                },
                                label = { Text("App name (e.g. Prisma 3D)") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("phone_app_search_input")
                            )
                            IconButton(
                                onClick = { onRefreshStatus(appSearchInput) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Filled.PhoneAndroid, contentDescription = "Scan installed apps")
                            }
                        }

                        if (uiState.matchedInstalledApps.isEmpty()) {
                            Text(
                                text = "No installed launcher app matched \"$appSearchInput\". Search Play Store or Web to install or look up workflow steps:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            uiState.matchedInstalledApps.take(5).forEach { app ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onLaunchInstalledApp(app.packageName) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = app.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = app.packageName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        TextButton(onClick = { onLaunchInstalledApp(app.packageName) }) {
                                            Text("Open")
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(
                                                Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onSearchPlayStore(uiState.missingAppQuery ?: appSearchInput) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play Store", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { onSearchWeb("${uiState.missingAppQuery ?: appSearchInput} android guide") },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Web Search", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun Generated3dObjCard(
    mesh: GeneratedObjMesh,
    onOpenIn3dApp: () -> Unit
) {
    var yaw by remember { mutableFloatStateOf(0.55f) }
    var pitch by remember { mutableFloatStateOf(0.35f) }

    val edgeColor = MaterialTheme.colorScheme.secondary
    val vertexColor = MaterialTheme.colorScheme.primary
    val canvasBg = Color(0xFF09172B)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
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
                    Text("3D Mesh Ready (${mesh.fileName})", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${mesh.vertices.size} vertices • ${mesh.faces.size} faces • Drag to orbit",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.ViewInAr, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(canvasBg)
                    .pointerInput(mesh.fileName) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            yaw += dragAmount.x * 0.01f
                            pitch = (pitch + dragAmount.y * 0.01f).coerceIn(-1.4f, 1.4f)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val scale = size.minDimension * 0.38f

                    val cosY = cos(yaw)
                    val sinY = sin(yaw)
                    val cosP = cos(pitch)
                    val sinP = sin(pitch)

                    val projected = mesh.vertices.map { v: Vec3f ->
                        val x1 = v.x * cosY - v.z * sinY
                        val z1 = v.x * sinY + v.z * cosY
                        val y2 = v.y * cosP - z1 * sinP
                        val z2 = v.y * sinP + z1 * cosP
                        val persp = 3.2f / (3.2f + z2).coerceAtLeast(0.6f)
                        Offset(cx + x1 * scale * persp, cy - y2 * scale * persp)
                    }

                    mesh.faces.forEach { face ->
                        for (i in face.indices) {
                            val a = projected[face[i]]
                            val b = projected[face[(i + 1) % face.size]]
                            drawLine(
                                color = edgeColor.copy(alpha = 0.85f),
                                start = a,
                                end = b,
                                strokeWidth = 2.2f,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    projected.forEach { pt ->
                        drawCircle(
                            color = vertexColor.copy(alpha = 0.9f),
                            radius = 3.2f,
                            center = pt
                        )
                    }
                }
            }

            Button(
                onClick = onOpenIn3dApp,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("phone_share_obj_button")
            ) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Import / Open .OBJ in Prisma 3D")
            }
        }
    }
}
