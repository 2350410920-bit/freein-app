package ai.freein.app.ui

import ai.freein.app.AppSettings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contrast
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
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: ChatViewModel, dark: Boolean = true, onToggleTheme: () -> Unit = {}) {
    val state by vm.state.collectAsState()
    var input by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size, state.activity.size, state.messages.lastOrNull()?.text) {
        val total = state.messages.size + state.activity.size
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    Box(modifier = Modifier.fillMaxSize().background(Freein.colors.bg)) {
        DotGrid(modifier = Modifier.fillMaxSize())
        Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Freein.colors.bg,
                    titleContentColor = Freein.colors.ink,
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "freein",
                            fontFamily = Mali,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            fontSize = 20.sp,
                        )
                        Text(
                            "bot",
                            fontSize = 11.sp,
                            color = Freein.colors.ink2,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .border(1.dp, Freein.colors.line2, RoundedCornerShape(50))
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier
                            .size(40.dp)
                            .border(1.dp, Freein.colors.line2, CircleShape),
                    ) {
                        Icon(
                            Icons.Filled.Contrast,
                            contentDescription = if (dark) "Switch to light" else "Switch to dark",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = { showSettings = true },
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(40.dp)
                            .border(1.dp, Freein.colors.line2, CircleShape)
                            .testTag("settings"),
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", modifier = Modifier.size(18.dp))
                    }
                },
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("input"),
                    placeholder = { Text("Ask In anything…") },
                    singleLine = true,
                )
                Button(
                    onClick = {
                        val text = input
                        if (text.isNotBlank()) {
                            input = ""
                            vm.send(text)
                        }
                    },
                    enabled = true,
                    shape = CircleShape,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(56.dp)
                        .testTag("send"),
                ) {
                    Text(if (state.running) "…" else "↑", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (state.messages.isEmpty()) {
                Text(
                    "Free, because sponsors pay for it.",
                    fontSize = 11.sp,
                    color = Freein.colors.ink2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                )
            }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.modelsError != null && state.messages.isEmpty()) {
                Text(
                    text = "Could not load models: ${state.modelsError}",
                    color = Freein.colors.ink2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (state.messages.isEmpty()) {
                EmptyState(onStarter = { input = it }, modifier = Modifier.weight(1f))
            } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("chat"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.messages.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                            Text(
                                "It reads, writes and runs things in one folder. Every write and every command waits for you.",
                                fontSize = 12.sp,
                                color = Freein.colors.ink2,
                            )
                            Text(
                                "Workspace: ${state.workspacePath}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Freein.colors.ink2,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
                items(state.messages, key = { it.id }) { message -> MessageBubble(message) }
                if (state.activity.isNotEmpty()) {
                    item { Text("Agent activity", fontSize = 11.sp, color = Freein.colors.ink2, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 8.dp)) }
                    items(state.activity, key = { it.id }) { item -> ActivityCard(item) }
                }
            }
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
            models = state.models.map { it.label ?: it.id },
            onDismiss = { showSettings = false },
            onSave = {
                vm.updateSettings(it)
                showSettings = false
            },
        )
    }
}

@Composable
private fun EmptyState(onStarter: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Freein.colors
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val h = maxHeight
        // Order of sacrifice as the height falls: the mascot, then the gaps, then the
        // headline. The bubble is decoration and goes first of all. The cards never shrink:
        // they are the only thing to tap.
        val mascot = when {
            h >= 560.dp -> 168.dp
            h >= 460.dp -> 140.dp
            h >= 400.dp -> 116.dp
            h >= 320.dp -> 88.dp
            else -> 56.dp
        }
        val headline = when {
            h >= 400.dp -> 22.sp
            h >= 320.dp -> 19.sp
            else -> 16.sp
        }
        val showBubble = h >= 320.dp
        val gapAboveMascot = when {
            h >= 460.dp -> 20.dp
            h >= 320.dp -> 8.dp
            else -> 4.dp
        }
        val gapAboveHeadline = when {
            h >= 460.dp -> 18.dp
            h >= 320.dp -> 8.dp
            else -> 4.dp
        }
        val gapAboveCards = when {
            h >= 460.dp -> 24.dp
            h >= 320.dp -> 10.dp
            else -> 6.dp
        }
        val cardGap = if (h >= 400.dp) 8.dp else 6.dp

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // If even the smallest of those does not fit, this scrolls rather than crops.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (showBubble) Text(
                    "Hi, I'm In. Tap something to start.",
                    fontSize = 13.sp,
                    color = c.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .border(1.dp, c.line2, RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Mascot(
                    modifier = Modifier.padding(top = gapAboveMascot).size(mascot),
                    color = c.ink,
                    eyeColor = c.bg,
                )
                Text(
                    "What can I help you with today?",
                    fontSize = headline,
                    fontWeight = FontWeight.Bold,
                    color = c.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = gapAboveHeadline),
                )
            }
            Starter(">_", "Install freein", "One command in the terminal",
                "How do I install freein?", onStarter, Modifier.padding(top = gapAboveCards))
            Starter("{ }", "Fix an error", "Paste the error message",
                "Fix this error: ", onStarter, Modifier.padding(top = cardGap).padding(bottom = 12.dp))
        }
    }
}

/**
 * The dot grid the artboard puts behind the empty state: one row and column of dots every
 * 18dp, in the line colour, so it reads as texture rather than pattern.
 */
@Composable
private fun DotGrid(modifier: Modifier = Modifier) {
    val dot = Freein.colors.line
    Canvas(modifier = modifier) {
        val step = 18.dp.toPx()
        val radius = 1.1f.dp.toPx()
        var y = step
        while (y < size.height) {
            var x = step
            while (x < size.width) {
                drawCircle(color = dot, radius = radius, center = Offset(x, y))
                x += step
            }
            y += step
        }
    }
}

/**
 * The mascot, drawn from the same path the web page uses: a blob, two eyes, a smile and an
 * antenna. Scaled from its 120x120 viewBox, so it is the same character on both surfaces.
 */
@Composable
private fun Mascot(modifier: Modifier = Modifier, color: Color, eyeColor: Color) {
    Canvas(modifier = modifier) {
        val s = size.minDimension / 120f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)

        // antenna
        drawCircle(color, radius = 7f * s, center = p(89f, 13f))
        val stem = Path().apply {
            moveTo(60f * s, 34f * s)
            cubicTo(54f * s, 20f * s, 66f * s, 8f * s, 78f * s, 16f * s)
        }
        drawPath(stem, color, style = Stroke(width = 4.5f * s, cap = StrokeCap.Round))

        // body: the same four curves as the page's path, not an oval that stands in for it
        val body = Path().apply {
            moveTo(60f * s, 31f * s)
            cubicTo(91f * s, 31f * s, 106f * s, 50f * s, 106f * s, 73f * s)
            cubicTo(106f * s, 98f * s, 87f * s, 111f * s, 60f * s, 111f * s)
            cubicTo(33f * s, 111f * s, 14f * s, 98f * s, 14f * s, 73f * s)
            cubicTo(14f * s, 50f * s, 29f * s, 31f * s, 60f * s, 31f * s)
            close()
        }
        drawPath(body, color)

        // eyes
        drawOval(eyeColor, topLeft = p(39f, 58f), size = Size(12f * s, 18f * s))
        drawOval(eyeColor, topLeft = p(69f, 58f), size = Size(12f * s, 18f * s))

        // smile
        val smile = Path().apply {
            moveTo(51f * s, 85f * s)
            quadraticBezierTo(60f * s, 93f * s, 69f * s, 85f * s)
        }
        drawPath(smile, eyeColor, style = Stroke(width = 4.5f * s, cap = StrokeCap.Round))
    }
}

@Composable
private fun Starter(
    mark: String,
    title: String,
    sub: String,
    prompt: String,
    onStarter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Freein.colors
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, c.line, shape)
            .clickable { onStarter(prompt) }
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            mark,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            color = c.ink2,
            modifier = Modifier.width(32.dp).padding(top = 1.dp),
        )
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
            Text(sub, fontSize = 12.sp, color = c.ink2)
        }
    }
}

@Composable
private fun MessageBubble(message: UiMessage) {
    val c = Freein.colors
    val isUser = message.role == "user"
    val shape = RoundedCornerShape(16.dp)
    val background = if (isUser) c.ink else c.bg2
    val textColor = when {
        isUser -> c.bg
        message.error -> c.ink2
        else -> c.ink
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .background(background, shape)
                .then(if (isUser) Modifier else Modifier.border(1.dp, if (message.error) c.line2 else c.line, shape))
                .padding(12.dp),
        ) {
            SelectionContainer {
                Text(
                    text = if (message.text.isEmpty()) "…" else message.text,
                    color = textColor,
                    fontSize = 15.sp,
                    fontFamily = Mali,
                )
            }
        }
    }
}

@Composable
private fun ActivityCard(item: ActivityItem) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("activity-${item.tool}"),
        colors = CardDefaults.cardColors(containerColor = Freein.colors.bg2),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (item.pending) "● " else if (item.ok) "✓ " else "✕ ",
                    color = if (item.pending) Freein.colors.ink2 else Freein.colors.ink,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
                Text(item.title, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Freein.colors.ink)
                Text("  ${item.tool}", fontSize = 11.sp, color = Freein.colors.ink2, fontFamily = FontFamily.Monospace)
            }
            SelectionContainer {
                Text(
                    item.detail,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Freein.colors.ink2,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .heightIn(max = 256.dp)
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
                    color = Freein.colors.ink2,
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
private fun SettingsDialog(
    settings: AppSettings,
    models: List<String>,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit,
) {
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
                ModelPicker(models = models, selected = model, onPick = { model = it })
                Text("The key stays in this app's private storage. Nothing is sent anywhere except the endpoint above.", fontSize = 11.sp, color = Freein.colors.ink2)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(AppSettings(baseUrl.trim(), apiKey.trim(), model.trim())) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
