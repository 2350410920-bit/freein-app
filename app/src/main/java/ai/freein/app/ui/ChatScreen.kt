package ai.freein.app.ui

import ai.freein.app.AppSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: ChatViewModel) {
    val state by vm.state.collectAsState()
    var input by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size, state.activity.size, state.messages.lastOrNull()?.text) {
        val total = state.messages.size + state.activity.size
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("freein", fontWeight = FontWeight.SemiBold) },
                actions = {
                    ModelPicker(
                        models = state.models.map { it.label ?: it.id },
                        selected = state.settings.model,
                        onPick = { vm.updateSettings(state.settings.copy(model = it)) },
                    )
                    IconButton(onClick = { showSettings = true }, modifier = Modifier.testTag("settings")) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("input"),
                    placeholder = { Text("Ask the agent to do something") },
                    maxLines = 4,
                )
                Button(
                    onClick = {
                        val text = input
                        input = ""
                        vm.send(text)
                    },
                    enabled = !state.running && input.isNotBlank(),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .testTag("send"),
                ) {
                    Text(if (state.running) "…" else "Send")
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.modelsError != null && state.messages.isEmpty()) {
                Text(
                    text = "Could not load models: ${state.modelsError}",
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("chat"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.messages.isEmpty()) {
                    item { EmptyState(state.workspacePath) }
                }
                items(state.messages, key = { it.id }) { message -> MessageBubble(message) }
                if (state.activity.isNotEmpty()) {
                    item { Text("Agent activity", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(top = 8.dp)) }
                    items(state.activity, key = { it.id }) { item -> ActivityCard(item) }
                }
            }
        }
    }

    state.approval?.let { approval ->
        ApprovalDialog(approval = approval, onAnswer = { vm.answerApproval(it) })
    }

    if (showSettings) {
        SettingsDialog(
            settings = state.settings,
            onDismiss = { showSettings = false },
            onSave = {
                vm.updateSettings(it)
                showSettings = false
            },
        )
    }
}

@Composable
private fun EmptyState(workspacePath: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 48.dp)) {
        Text("A coding agent for your phone", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "It reads, writes and runs things inside one folder. Every write and every shell command waits for your approval.",
            fontSize = 13.sp,
            color = Color.Gray,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            "Workspace: $workspacePath",
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = Color.Gray,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun MessageBubble(message: UiMessage) {
    val isUser = message.role == "user"
    val background = when {
        message.error -> Color(0xFF3A1420)
        isUser -> Color(0xFF1D2B4F)
        else -> Color(0xFF16161C)
    }
    val textColor = if (message.error) Color(0xFFFF8A9B) else Color(0xFFE9E9F0)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .background(background, RoundedCornerShape(14.dp))
                .padding(12.dp),
        ) {
            SelectionContainer {
                Text(
                    text = if (message.text.isEmpty()) "…" else message.text,
                    color = textColor,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun ActivityCard(item: ActivityItem) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("activity-${item.tool}"),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121218)),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (item.pending) "● " else if (item.ok) "✓ " else "✕ ",
                    color = when {
                        item.pending -> Color(0xFFE8C46A)
                        item.ok -> Color(0xFF6AD39B)
                        else -> Color(0xFFFF8A9B)
                    },
                    fontSize = 13.sp,
                )
                Text(item.title, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                Text("  ${item.tool}", fontSize = 11.sp, color = Color.Gray)
            }
            SelectionContainer {
                Text(
                    item.detail,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFFB9B9C6),
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
        }
    }
}

@Composable
private fun ApprovalDialog(approval: ApprovalRequest, onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text(approval.title) },
        text = {
            Column {
                Text(
                    if (approval.diff != null) "This is what will change:" else "This is what will run:",
                    fontSize = 12.sp,
                    color = Color.Gray,
                )
                SelectionContainer {
                    Text(
                        text = approval.detail,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                            .testTag("diff"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAnswer(true) }, modifier = Modifier.testTag("approve")) { Text("Approve") }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer(false) }, modifier = Modifier.testTag("deny")) { Text("Deny") }
        },
    )
}

@Composable
private fun ModelPicker(models: List<String>, selected: String, onPick: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.testTag("model-picker")) {
            Text(selected, fontSize = 12.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (models.isEmpty()) {
                DropdownMenuItem(text = { Text("no models loaded", fontSize = 12.sp) }, onClick = { expanded = false })
            }
            models.forEach { model ->
                DropdownMenuItem(
                    text = { Text(model, fontSize = 12.sp) },
                    onClick = {
                        expanded = false
                        onPick(model)
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingsDialog(settings: AppSettings, onDismiss: () -> Unit, onSave: (AppSettings) -> Unit) {
    var baseUrl by remember { mutableStateOf(settings.baseUrl) }
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var model by remember { mutableStateOf(settings.model) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Endpoint (OpenAI-compatible base URL)") },
                    singleLine = true,
                    modifier = Modifier.testTag("base-url"),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Your freein key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.testTag("api-key"),
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.testTag("model-field"),
                )
                Text("The key stays in this app's private storage. Nothing is sent anywhere except the endpoint above.", fontSize = 11.sp, color = Color.Gray)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(AppSettings(baseUrl.trim(), apiKey.trim(), model.trim())) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
