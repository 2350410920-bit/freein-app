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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import ai.freein.app.ui.shell.D
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import ai.freein.app.ui.PlexMono
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Manrope
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: ChatViewModel,
    dark: Boolean = true,
    onToggleTheme: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val state by vm.state.collectAsState()
    // An error in the conversation is felt as well as read: one short buzz, the platform's own
    // "something went wrong" feel, and only when a new error appears.
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val lastError = state.messages.lastOrNull()?.takeIf { it.error }
    LaunchedEffect(lastError?.id) {
        if (lastError != null) {
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        }
    }
    // What someone typed survives a rotation: it is the only copy of their words.
    var input by rememberSaveable { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size, state.activity.size, state.messages.lastOrNull()?.text) {
        val total = state.messages.size + state.activity.size
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    Box(modifier = Modifier.fillMaxSize().background(Freein.colors.bg)) {
        Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Row(
                // The window is edge to edge, so the bar has to move itself down or it is drawn
                // under the clock: statusBarsPadding first, then the bar's own 56 dp.
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val chatLook = rememberInfiniteTransition(label = "chatLook")
                val chatLookX by chatLook.animateFloat(
                    initialValue = -10f,
                    targetValue = 10f,
                    animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
                    label = "chatLookX",
                )
                val waitingForFirstToken = state.running &&
                    (state.messages.lastOrNull()?.let { it.role != "assistant" || it.text.isBlank() } ?: true)
                ai.freein.app.ui.shell.IconCircle(
                    onClick = onBack,
                    tag = "chatBack",
                    borderColor = D.border,
                ) { ai.freein.app.ui.shell.ChevronLeft(D.ink) }
                Spacer(Modifier.weight(1f))
                // Until the first token of a turn arrives the eyes look left and right: the screen
                // is working, and a still face reads as a screen that has stopped.
                ai.freein.app.ui.shell.MascotMark(
                    block = 30.dp,
                    disc = 28.dp,
                    discColor = D.ink,
                    eyeColor = D.bg,
                    rings = false,
                    eyeDx = if (waitingForFirstToken) chatLookX else 0f,
                )
                Spacer(Modifier.weight(1f))
                ai.freein.app.ui.shell.IconCircle(
                    onClick = { vm.newChat() },
                    tag = "newChat",
                    borderColor = D.border,
                ) { ai.freein.app.ui.shell.PlusGlyph(D.ink) }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(D.composerH)
                    .clip(RoundedCornerShape(D.rField))
                    .background(D.surface)
                    .padding(start = 16.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (input.isEmpty()) {
                        Text("Ask anything...", color = D.placeholder, fontSize = D.tBody)
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        textStyle = TextStyle(color = D.ink, fontSize = D.tBody, fontFamily = Manrope),
                        cursorBrush = SolidColor(D.ink),
                        modifier = Modifier.fillMaxWidth().testTag("input"),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(D.sendSize)
                        .clip(CircleShape)
                        .background(D.ink)
                        .clickable {
                            if (state.running) {
                                vm.stop()
                            } else {
                                val text = input
                                if (text.isNotBlank()) {
                                    input = ""
                                    vm.send(text)
                                }
                            }
                        }
                        .testTag(if (state.running) "stop" else "send"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.running) {
                        // A square, not an ellipsis: the same control stops the turn it started.
                        Box(Modifier.size(11.dp).clip(RoundedCornerShape(2.dp)).background(D.bg))
                    } else {
                        ai.freein.app.ui.shell.ArrowUp(D.bg)
                    }
                }
            }
            if (state.messages.isEmpty()) {
                Text(
                    "Free, because sponsors pay for it.",
                    fontSize = 12.sp,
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                // The house line marks a completed answer, not "the last thing on screen": an
                // error, a stopped turn, a tool failure and a half-streamed answer are not answers,
                // and a sponsor line under a failure reads as if the ad caused it.
                val lastAnswerIndex = state.messages.indexOfLast { it.role == "assistant" }
                val turnFinished = !state.running && !state.waiting && !state.turnFailed
                itemsIndexed(state.messages, key = { _, m -> m.id }) { index, message ->
                    val finishedAnswer = message.role == "assistant" &&
                        !message.error &&
                        !message.stopped &&
                        message.text.isNotBlank() &&
                        (index != lastAnswerIndex || turnFinished)
                    MessageBubble(
                        message,
                        sponsored = finishedAnswer,
                        onOpenSettings = { showSettings = true },
                    )
                }
                if (state.waiting) {
                    item {
                        Text(
                            ChatViewModel.NO_ANSWER,
                            fontSize = 13.sp,
                            color = Freein.colors.ink2,
                            modifier = Modifier.fillMaxWidth().testTag("waiting-line"),
                        )
                    }
                }
                if (state.activity.isNotEmpty()) {
                    item { Text("Agent activity", fontSize = 11.sp, color = Freein.colors.ink2, fontFamily = PlexMono, modifier = Modifier.padding(top = 8.dp)) }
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
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The cards keep their height - they are the only thing to tap - so the mascot gets
        // whatever is left over, measured rather than guessed. Landscape and the keyboard
        // both take about half the screen; in those the bubble goes, then the mascot, and
        // the headline shrinks. Nothing is ever cut off at the top.
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val slot = maxHeight
            val roomy = slot >= 300.dp
            val showBubble = slot >= 240.dp
            val headlineSize = when {
                slot >= 460.dp -> 22.sp
                slot >= 300.dp -> 20.sp
                else -> 17.sp
            }
            val gapTop = if (roomy) 20.dp else 6.dp
            val gapHead = if (roomy) 18.dp else 6.dp
            val reserve = (if (showBubble) 42.dp else 0.dp) +
                (if (slot >= 460.dp) 64.dp else 44.dp) + gapTop + gapHead
            val mascot = (slot - reserve).coerceIn(0.dp, 160.dp)
            // Landscape on a phone leaves under 20dp between the bar and the cards. A line of
            // the headline needs more than that, and half a line reads as a bug, so below
            // 48dp the cards are the whole empty state.
            if (slot >= 48.dp) Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (showBubble) {
                    Text(
                        "Hi, I'm In. Tap something to start.",
                        fontSize = 13.sp,
                        color = c.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .border(1.dp, c.line2, RoundedCornerShape(50))
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
                if (mascot >= 40.dp) {
                    Mascot(
                        modifier = Modifier.padding(top = gapTop).size(mascot),
                        color = c.ink,
                        eyeColor = c.bg,
                    )
                }
                Text(
                    "What can I help you with today?",
                    fontSize = headlineSize,
                    lineHeight = headlineSize * 1.18f,
                    fontWeight = FontWeight.Bold,
                    color = c.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .padding(top = if (mascot >= 40.dp) gapHead else gapTop),
                )
            }
        }
        Starter(">_", "Install freein", "One command in the terminal",
            "How do I install freein?", onStarter, Modifier.padding(top = 6.dp))
        Starter("{ }", "Fix an error", "Paste the error message",
            "Fix this error: ", onStarter, Modifier.padding(top = 12.dp).padding(bottom = 10.dp))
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
internal fun MascotPublic(modifier: Modifier = Modifier, color: Color, eyeColor: Color) =
    Mascot(modifier = modifier, color = color, eyeColor = eyeColor)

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
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, c.line, shape)
            .clickable { onStarter(prompt) }
            .padding(horizontal = 15.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            mark,
            fontFamily = PlexMono,
            fontSize = 12.sp,
            color = c.ink2,
            modifier = Modifier.width(26.dp).padding(top = 2.dp),
            maxLines = 1,
            softWrap = false,
        )
        Column(modifier = Modifier.padding(start = 10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
            Text(sub, fontSize = 12.sp, color = c.ink2, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun MessageBubble(message: UiMessage, sponsored: Boolean = false, onOpenSettings: () -> Unit = {}) {
    val c = Freein.colors
    if (message.text.startsWith("Add your freein key")) {
        // A bare sentence in a bubble reads like a dead end. This is a door, so it looks
        // like one: the mascot, what is missing, and where to fix it.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenSettings() }
                .border(1.dp, c.line2, RoundedCornerShape(15.dp))
                .padding(horizontal = 15.dp, vertical = 12.dp)
                .testTag("key-prompt"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Mascot(modifier = Modifier.size(24.dp), color = c.ink, eyeColor = c.bg)
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Add your freein key", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                Text("Open settings to paste it", fontSize = 12.sp, color = c.ink2, modifier = Modifier.padding(top = 3.dp))
            }
            Text("→", fontSize = 18.sp, color = c.ink)
        }
        return
    }
    val isUser = message.role == "user"
    val shape = RoundedCornerShape(20.dp)
    val background = if (isUser) c.ink else c.bg2
    val textColor = when {
        isUser -> c.bg
        message.error -> c.ink2
        else -> c.ink
    }
    if (!isUser) {
        // The frame draws the answer as plain text on the page, with a terminal card for a
        // command and a sponsored line under the turn. No bubble, and no face beside it.
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            val text = if (message.text.isEmpty()) "…" else message.text
            if (message.error) {
                Text(
                    text = text,
                    color = textColor,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontFamily = Manrope,
                )
            } else {
                segments(text).forEach { segment ->
                    when (segment) {
                        is Segment.Prose -> SelectionContainer {
                            Text(
                                text = segment.text,
                                color = textColor,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                fontFamily = Manrope,
                            )
                        }
                        is Segment.Command -> CodeCard(segment.code)
                    }
                }
            }
            if (sponsored) {
                Text(
                    "Sponsored · This spot is open to sponsors",
                    color = c.ink2,
                    fontSize = 11.sp,
                    fontFamily = Manrope,
                    modifier = Modifier.padding(top = 10.dp).testTag("sponsored"),
                )
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                // A bubble is the size of what it says, up to most of the screen, instead of
                // every message being the same wide box whether it is "Done." or a paragraph.
                .widthIn(max = 320.dp)
                .background(background, shape)
                .padding(12.dp),
        ) {
            SelectionContainer {
                Text(
                    text = if (message.text.isEmpty()) "…" else message.text,
                    color = textColor,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontFamily = Manrope,
                )
            }
        }
    }
}

/** One piece of an answer: prose, or a command the frame draws as a terminal card. */
internal sealed interface Segment {
    data class Prose(val text: String) : Segment
    data class Command(val code: String) : Segment
}

/**
 * Splits an answer into prose and commands. A fenced block is a command; so is a line that is only
 * a shell command, because a model writing `curl ...` on its own line means "run this".
 */
internal fun segments(text: String): List<Segment> {
    val out = mutableListOf<Segment>()
    val fence = Regex("```[a-zA-Z]*\\n?([\\s\\S]*?)```")
    var at = 0
    for (m in fence.findAll(text)) {
        val before = text.substring(at, m.range.first).trim()
        if (before.isNotEmpty()) out += Segment.Prose(before)
        out += Segment.Command(m.groupValues[1].trim())
        at = m.range.last + 1
    }
    val rest = text.substring(at).trim()
    if (rest.isEmpty()) return out
    val commandPrefixes = listOf("curl ", "wget ", "npm ", "npx ", "git ", "adb ", "sh ", "$ ")
    val lines = rest.lines()
    val commandLines = lines.filter { line -> commandPrefixes.any { line.trim().startsWith(it) } }
    if (commandLines.isEmpty()) {
        out += Segment.Prose(rest)
        return out
    }
    val prose = lines.filter { it !in commandLines }.joinToString("\n").trim()
    if (prose.isNotEmpty()) out += Segment.Prose(prose)
    commandLines.forEach { out += Segment.Command(it.trim().removePrefix("$ ")) }
    return out
}

/** The frame's terminal card: a label and Copy in the header, the command in monospace below. */
@Composable
private fun CodeCard(code: String) {
    val c = Freein.colors
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // Read here, in the composable: LocalHapticFeedback.current is a composable getter and cannot be
    // called from inside the click lambda the patch put it in.
    val copyHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .background(c.bg2, RoundedCornerShape(14.dp))
            .border(1.dp, c.line, RoundedCornerShape(14.dp))
            .testTag("code-block"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("terminal", fontSize = 11.sp, fontFamily = PlexMono, color = c.ink2)
            Spacer(Modifier.weight(1f))
            Text(
                "Copy",
                fontSize = 12.sp,
                color = c.ink2,
                modifier = Modifier
                    .clickable {
                        // Copying is a thing that happened; say so with the platform's short tick.
                        copyHaptics.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove
                        )
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(code))
                    }
                    .testTag("copy"),
            )
        }
        Text(
            text = code,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontFamily = PlexMono,
            color = c.ink,
            modifier = Modifier.padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        )
    }
}

@Composable
private fun ActivityCard(item: ActivityItem) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Freein.colors.line, RoundedCornerShape(15.dp))
            .testTag("activity-${item.tool}"),
        shape = RoundedCornerShape(15.dp),
        colors = CardDefaults.cardColors(containerColor = Freein.colors.bg2),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (item.pending) "● " else if (item.ok) "✓ " else "✕ ",
                    color = if (item.pending) Freein.colors.ink2 else Freein.colors.ink,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
                Text(item.title, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Freein.colors.ink)
                Text("  ${item.tool}", fontSize = 11.sp, color = Freein.colors.ink2, fontFamily = PlexMono)
            }
            SelectionContainer {
                Text(
                    item.detail,
                    fontSize = 11.sp,
                    fontFamily = PlexMono,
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
                        fontFamily = PlexMono,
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
