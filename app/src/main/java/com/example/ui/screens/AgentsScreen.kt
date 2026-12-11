package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.data.AgentTask
import com.example.core.data.AgentType
import com.example.core.data.TaskStatus
import com.example.core.data.UiState
import com.example.ui.components.AstraEmptyState
import com.example.ui.components.AstraMarkdownView
import com.example.ui.components.TaskStatusPill

@Composable
fun AgentsScreen(
    tasksState: UiState<List<AgentTask>>,
    onLaunchTask: (name: String, description: String, agent: AgentType, requireApproval: Boolean) -> Unit,
    onApproveTask: (AgentTask) -> Unit,
    onStopTask: (AgentTask) -> Unit,
    onDeleteTask: (String) -> Unit,
    onOpenPhonePilot: (String) -> Unit = {}
) {
    var goalName by remember { mutableStateOf("") }
    var goalDetails by remember { mutableStateOf("") }
    var selectedAgent by remember { mutableStateOf(AgentType.ORCHESTRATOR) }
    var requireApproval by remember { mutableStateOf(true) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Column {
                    Text("Agent Center", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Central Orchestrator & 7 Specialist Agents with persistent task state",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Specialist Agent Cards Strip
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AgentType.entries.forEach { agent ->
                        val selected = selectedAgent == agent
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .width(196.dp)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { selectedAgent = agent }
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = agentIcon(agent),
                                    contentDescription = agent.title,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = agent.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = agent.specialty,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }

            // Orchestrator Launcher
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
                        Text(
                            text = "Assign Task to ${selectedAgent.title}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = goalName,
                            onValueChange = { goalName = it },
                            label = { Text("Task Name") },
                            placeholder = { Text("e.g., Audit Kotlin architecture or research WebGPU") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_task_name_input")
                        )
                        OutlinedTextField(
                            value = goalDetails,
                            onValueChange = { goalDetails = it },
                            label = { Text("Instructions & Constraints") },
                            placeholder = { Text("Describe deliverables, constraints, or dependencies…") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_task_desc_input")
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { requireApproval = !requireApproval }
                        ) {
                            Checkbox(
                                checked = requireApproval,
                                onCheckedChange = { requireApproval = it }
                            )
                            Text(
                                text = "Require permission approval after planning step",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                if (selectedAgent == AgentType.PHONE_PILOT) {
                                    val combined = listOf(goalName.trim(), goalDetails.trim())
                                        .filter { it.isNotBlank() }
                                        .joinToString(" — ")
                                    goalName = ""
                                    goalDetails = ""
                                    onOpenPhonePilot(combined)
                                } else {
                                    val name = goalName.ifBlank { goalDetails.take(60) }
                                    val desc = goalDetails.ifBlank { name }
                                    goalName = ""
                                    goalDetails = ""
                                    onLaunchTask(name, desc, selectedAgent, requireApproval)
                                }
                            },
                            enabled = selectedAgent == AgentType.PHONE_PILOT || goalName.isNotBlank() || goalDetails.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("agent_launch_button")
                        ) {
                            Icon(
                                if (selectedAgent == AgentType.PHONE_PILOT) Icons.Filled.PhoneAndroid else Icons.Filled.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (selectedAgent == AgentType.PHONE_PILOT) "Open Phone Pilot Controller" else "Plan & Launch Task")
                        }
                    }
                }
            }

            item {
                Text("Task Execution & History", style = MaterialTheme.typography.titleLarge)
            }

            when (tasksState) {
                is UiState.Loading -> item {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                is UiState.Error -> item {
                    Text(tasksState.message, color = MaterialTheme.colorScheme.error)
                }

                is UiState.Success -> {
                    if (tasksState.data.isEmpty()) {
                        item {
                            AstraEmptyState(
                                icon = Icons.Filled.Psychology,
                                title = "No agent tasks yet",
                                subtitle = "Launch a task above to watch real structured planning, permission gates, execution logs, and Review Agent verification."
                            )
                        }
                    } else {
                        items(tasksState.data, key = { it.id }) { task ->
                            AgentTaskCard(
                                task = task,
                                onApprove = { onApproveTask(task) },
                                onStop = { onStopTask(task) },
                                onDelete = { onDeleteTask(task.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentTaskCard(
    task: AgentTask,
    onApprove: () -> Unit,
    onStop: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(task.parsedStatus != TaskStatus.COMPLETED) }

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
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(task.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${task.parsedAgentType.title} • ${task.progressPercent}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TaskStatusPill(task.parsedStatus)
                Icon(Icons.Filled.ExpandMore, contentDescription = "Toggle details")
            }

            LinearProgressIndicator(
                progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )

            if (task.parsedStatus == TaskStatus.WAITING_FOR_APPROVAL) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Approval required to execute ${task.steps.size} planned steps.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Button(onClick = onApprove, shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Approve")
                        }
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (task.steps.isNotEmpty()) {
                        Text("Planned Steps", style = MaterialTheme.typography.labelLarge)
                        task.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (task.logs.isNotEmpty()) {
                        Text("Execution Logs", style = MaterialTheme.typography.labelLarge)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                task.logs.takeLast(8).forEach { log ->
                                    Text("• $log", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    if (task.errorHistory.isNotEmpty()) {
                        Text(
                            text = "Errors: ${task.errorHistory.joinToString("; ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (!task.verificationNotes.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Review Agent Verification", style = MaterialTheme.typography.labelLarge)
                                Text(task.verificationNotes, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    if (!task.resultText.isNullOrBlank()) {
                        Text("Verified Output", style = MaterialTheme.typography.labelLarge)
                        AstraMarkdownView(markdown = task.resultText)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (task.parsedStatus == TaskStatus.RUNNING || task.parsedStatus == TaskStatus.PLANNING) {
                            OutlinedButton(
                                onClick = onStop,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Stop")
                            }
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete task")
                        }
                    }
                }
            }
        }
    }
}

private fun agentIcon(agent: AgentType): ImageVector = when (agent) {
    AgentType.ORCHESTRATOR -> Icons.Filled.Psychology
    AgentType.RESEARCH -> Icons.Filled.TravelExplore
    AgentType.CODING -> Icons.Filled.Code
    AgentType.PLANNING -> Icons.Filled.Route
    AgentType.DOCUMENT -> Icons.Filled.Description
    AgentType.ANALYSIS -> Icons.Filled.Analytics
    AgentType.CREATIVE -> Icons.Filled.Palette
    AgentType.REVIEW -> Icons.AutoMirrored.Filled.FactCheck
    AgentType.PHONE_PILOT -> Icons.Filled.PhoneAndroid
}
