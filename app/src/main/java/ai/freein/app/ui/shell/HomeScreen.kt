package ai.freein.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Freein

/**
 * Frame "3 - Home": menu, wordmark, avatar, the idle mascot, the greeting, two starter chips
 * and the composer pinned to the bottom. The console is one tap away in the menu.
 */
@Composable
fun HomeScreen(
    userName: String,
    onSend: (String) -> Unit,
    onOpenConsole: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecent: () -> Unit,
    recentTitles: List<String> = emptyList(),
) {
    var text by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(D.bg)) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = D.gutter)
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleButton(onClick = { menu = !menu }, tag = "home-menu") {
                IconMenu(D.ink)
            }
            Spacer(Modifier.weight(1f))
            Text("freein", color = D.ink, fontSize = D.tWordmark, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(D.avatar)
                    .clip(CircleShape)
                    .background(D.surface)
                    .border(1.dp, D.border, CircleShape)
                    .testTag("home-avatar")
                    .clickable { sheet = true },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    userName.take(1).uppercase(),
                    color = D.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        if (menu) {
            Spacer(Modifier.height(D.gapS))
            MenuPanel(
                onOpenRecent = { menu = false; sheet = true },
                onOpenConsole = { menu = false; onOpenConsole() },
                onOpenSettings = { menu = false; onOpenSettings() },
            )
        }
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MascotIdle()
            Spacer(Modifier.height(D.gapL))
            Text("Hi, $userName", color = D.ink, fontSize = D.tTitle, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(D.gapXs))
            Text("What can I help with?", color = D.ink2, fontSize = D.tBody)
            Spacer(Modifier.height(D.gapL))
            Row(horizontalArrangement = Arrangement.spacedBy(D.gapS)) {
                Chip("Install freein") { text = "How do I install freein?" }
                Chip("Fix an error") { text = "Fix an error" }
            }
        }
        Spacer(Modifier.weight(1f))
        Composer(
            value = text,
            onValueChange = { text = it },
            onSend = {
                val t = text.trim()
                if (t.isNotEmpty()) {
                    text = ""
                    onSend(t)
                }
            },
        )
        Spacer(Modifier.height(D.gapM))
    }
    if (sheet) {
        RecentChatsSheet(
            titles = recentTitles,
            onPick = { t -> sheet = false; onSend(t) },
            onDismiss = { sheet = false },
        )
    }
    }
}

@Composable
private fun Composer(value: String, onValueChange: (String) -> Unit, onSend: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(D.composerH)
            .clip(RoundedCornerShape(D.rField))
            .background(D.surface)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text("Ask anything...", color = D.placeholder, fontSize = D.tBody)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(color = D.ink, fontSize = D.tBody),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(D.ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier.fillMaxWidth().testTag("input"),
            )
        }
        Box(
            Modifier
                .size(D.sendSize)
                .clip(CircleShape)
                .background(D.ink)
                .testTag("send")
                .clickable { onSend() },
            contentAlignment = Alignment.Center,
        ) {
            Text("↑", color = D.bg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Chip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .height(D.chipH)
            .clip(RoundedCornerShape(D.rChip))
            .border(1.dp, D.border, RoundedCornerShape(D.rChip))
            .clickable { onClick() }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = D.ink2, fontSize = D.tLabel)
    }
}

@Composable
private fun CircleButton(onClick: () -> Unit, tag: String, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(D.avatar)
            .clip(CircleShape)
            .testTag(tag)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun MenuPanel(
    onOpenRecent: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenConsole: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(D.rCard))
            .background(D.surface)
            .padding(vertical = 4.dp)
    ) {
        MenuRow("Recent chats", onOpenRecent, "menu-recent")
        MenuRow("Settings", onOpenSettings, "menu-settings")
        MenuRow("Console", onOpenConsole, "openBot")
    }
}

@Composable
private fun MenuRow(label: String, onClick: () -> Unit, tag: String = "") {
    Row(
        Modifier
            .fillMaxWidth()
            .height(D.rowH)
            .testTag(tag)
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = D.ink, fontSize = D.tBody)
        Spacer(Modifier.weight(1f))
        Text("›", color = D.ink3, fontSize = 16.sp)
    }
}

@Composable
private fun MascotIdle() {
    Box(Modifier.size(D.mascot), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(D.mascot)
                .clip(CircleShape)
                .background(D.surface)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Eye()
            Eye()
        }
    }
}

@Composable
private fun Eye() {
    Box(
        Modifier
            .width(10.dp)
            .height(16.dp)
            .clip(RoundedCornerShape(D.rPill))
            .background(D.ink)
    )
}

@Composable
private fun IconMenu(color: androidx.compose.ui.graphics.Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(2) {
            Box(
                Modifier
                    .width(16.dp)
                    .height(1.5.dp)
                    .background(color)
            )
        }
    }
}
