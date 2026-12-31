package ai.freein.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button

/**
 * The bot console, natively.
 *
 * It shows the same three things the page shows, from the same three endpoints: the runs and the
 * bots, the composer that starts a turn, and the card that follows that turn while it happens.
 * Nothing here invents a status: the card's rules live in [LiveCard] and the run record is what
 * settles a turn that never streamed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsoleScreen(
    vm: ConsoleViewModel,
    autoCode: String = "",
    onOpenWeb: () -> Unit = {},
    onClose: () -> Unit = {},
    onSignedIn: (String) -> Unit = {},
) {
    val ui by vm.ui.collectAsState()

    // The code the app already holds signs the console in once per launch: one POST, no typing,
    // and the cookie it returns is what the console calls carry after that.
    LaunchedEffect(autoCode) {
        if (autoCode.isNotBlank() && !vm.ui.value.signedIn) vm.signIn(autoCode)
    }
    var text by remember { mutableStateOf("") }
    var allow by remember { mutableStateOf(true) }
    var engine by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }

    Scaffold(
        containerColor = Freein.colors.bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Freein.colors.bg,
                    titleContentColor = Freein.colors.ink,
                ),
                title = { Text("console", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
                actions = {
                    TextButton(onClick = onOpenWeb, modifier = Modifier.testTag("openWebConsole")) {
                        Text("web", fontSize = 12.sp, color = Freein.colors.ink2)
                    }
                    IconButton(onClick = { vm.refresh() }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp).testTag("closeConsole")) {
                        Icon(Icons.Filled.Close, contentDescription = "Back to the chat", modifier = Modifier.size(18.dp))
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).testTag("consoleList"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!ui.signedIn) {
                item {
                    Section {
                        Text("This console needs your invite code once.", fontSize = 13.sp, color = Freein.colors.ink2)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it },
                                singleLine = true,
                                label = { Text("invite code") },
                                modifier = Modifier.weight(1f).testTag("consoleCode"),
                            )
                            Button(
                                onClick = { onSignedIn(code); vm.signIn(code) },
                                // Fixed, not squeezed: a button that sizes itself to the row wraps
                                // "Enter" one letter per line on a narrow phone.
                                modifier = Modifier.padding(start = 8.dp).size(width = 88.dp, height = 48.dp).testTag("consoleEnter"),
                            ) { Text("Enter", maxLines = 1, softWrap = false) }
                        }
                        if (ui.notice.isNotBlank()) Text(ui.notice, fontSize = 12.sp, color = Freein.colors.ink2)
                    }
                }
            }

            item {
                Section {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            placeholder = { Text("what should the bot do?") },
                            modifier = Modifier.weight(1f).testTag("consoleComposer"),
                        )
                        Button(
                            onClick = { vm.send(text, allow, engine); text = "" },
                            enabled = !ui.busy && text.isNotBlank(),
                            // 88x48 fits "Send" on one line at 360dp as well as 393dp. Left to
                            // size itself against a weighted field it wrapped one letter per line.
                            modifier = Modifier.padding(start = 8.dp).size(width = 88.dp, height = 48.dp).testTag("consoleSend"),
                        ) { Text(if (ui.busy) "…" else "Send", maxLines = 1, softWrap = false) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allow, onCheckedChange = { allow = it }, modifier = Modifier.testTag("allowBox"))
                        Text("Allow commands", fontSize = 12.sp)
                        Checkbox(checked = engine, onCheckedChange = { engine = it }, modifier = Modifier.padding(start = 12.dp).testTag("engineBox"))
                        Text("opencode", fontSize = 12.sp)
                    }
                    if (ui.notice.isNotBlank() && ui.signedIn) Text(ui.notice, fontSize = 12.sp, color = Freein.colors.ink2)
                }
            }

            ui.live?.let { card ->
                item { LiveSection(card = card, onDismiss = { vm.dismissLive() }) }
            }

            if (ui.bots.isNotEmpty()) {
                item {
                    Section {
                        Text("BOTS", fontSize = 11.sp, color = Freein.colors.ink2)
                        ui.bots.forEach { b ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(b.id, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Pill("${b.runs} runs")
                                Pill(statusLabel(b.lastStatus))
                                Text(whenText(b.lastAt), fontSize = 11.sp, color = Freein.colors.ink2)
                            }
                        }
                    }
                }
            }

            item { Text("RUNS", fontSize = 11.sp, color = Freein.colors.ink2) }

            if (ui.runs.isEmpty()) {
                item { Text("No runs yet", fontSize = 13.sp, color = Freein.colors.ink2) }
            }
            items(ui.runs) { run ->
                Section {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(whenText(run.at), fontSize = 11.sp, color = Freein.colors.ink2)
                        Pill(run.bot)
                        if (run.engine == "opencode") Pill("opencode")
                        Pill(statusLabel(run.status))
                        Text(run.id, fontSize = 10.sp, color = Freein.colors.ink2)
                    }
                    Text(run.message, fontSize = 12.sp, color = Freein.colors.ink)
                    run.steps.forEach { (tool, arg) ->
                        Text("$tool  $arg", fontSize = 11.sp, color = Freein.colors.ink2)
                    }
                    Text(run.answer, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun LiveSection(card: LiveCard, onDismiss: () -> Unit) {
    // A counter that only moves when the screen happens to redraw is not a counter. Tick it once a
    // second for as long as the turn is open, and stop the moment it is done.
    var ticks by remember(card.id) { mutableStateOf(0) }
    LaunchedEffect(card.id) {
        while (!card.done) {
            delay(1_000)
            ticks++
        }
    }
    Section {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill("opencode")
            Pill(card.label())
            val elapsed = remember(ticks) {
                ((System.currentTimeMillis() - card.startedAt) / 1000).coerceAtLeast(0)
            }
            Text("${elapsed}s", fontSize = 11.sp, color = Freein.colors.ink2)
            Box(Modifier.weight(1f))
            if (card.done) TextButton(onClick = onDismiss, modifier = Modifier.testTag("dismissLive")) { Text("clear", fontSize = 11.sp) }
        }
        // Queued and not started yet: say what is happening, because a ticking counter on its own
        // reads as a hang. The sentence is only used on this path, where the run really is held.
        if (!card.done && card.status != "running") {
            Text(
                ConsoleViewModel.QUEUED_NOTE,
                fontSize = 12.sp,
                color = Freein.colors.ink2,
                modifier = Modifier.testTag("queued-note"),
            )
        }
        card.tools.forEach { t ->
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(t.name.uppercase(), fontSize = 10.sp, color = Freein.colors.ink2)
                Text(t.arg, fontSize = 12.sp)
                if (t.out.isNotBlank()) Text(t.out, fontSize = 11.sp, color = Freein.colors.ink2)
            }
        }
        if (card.narration.isNotBlank() && card.done) {
            Text("earlier in this turn", fontSize = 10.sp, color = Freein.colors.ink2)
            Text(card.narration, fontSize = 11.sp, color = Freein.colors.ink2)
        }
        val shown = if (card.done) card.answer else card.answer
        if (shown.isNotBlank()) Text(stripLead(shown), fontSize = 13.sp)
        if (card.error.isNotBlank()) Text(card.error, fontSize = 13.sp, color = Freein.colors.ink)
    }
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Freein.colors.line2, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun Pill(label: String) {
    Text(
        label,
        fontSize = 10.sp,
        color = Freein.colors.ink2,
        modifier = Modifier
            .padding(start = 6.dp)
            .border(1.dp, Freein.colors.line2, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** The leading sponsored line is not part of what the bot said. Only the leading one. */
fun stripLead(s: String): String =
    s.replace(Regex("^\\s*>\\s*Sponsored:[^\\n]*\\n?"), "").trimStart('\n')

fun statusLabel(status: String): String = when (status) {
    "ok" -> "done"
    "error" -> "failed"
    "cancelled" -> "cancelled"
    "waiting_approval" -> "waiting for you"
    else -> status
}

/**
 * The worker sends ISO-8601 UTC. Shown in the phone's own zone, because a run at 23:30 in Bangkok
 * was reading "16:30" with nothing on the screen saying UTC. Falls back to the raw text when the
 * timestamp cannot be parsed, so a bad record shows what it said rather than nothing.
 */
fun whenText(iso: String): String = runCatching {
    java.time.Instant.parse(iso)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
}.getOrElse { iso.replace("T", " ").removeSuffix("Z").take(16) }
