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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The models the freein endpoint answers to. Kept here so the picker never names a model that does not exist. */
val SHELL_MODELS = listOf("freein-coder", "auto", "unlimited", "deepseek-v4.1-flash")

/**
 * Frame "5 - Settings": back, title, the signed-in avatar and name, one card of rows and the
 * sign-out button below it. A row's value is always the truth about what is saved right now.
 */
@Composable
fun SettingsScreen(
    userName: String,
    model: String,
    apiKeySet: Boolean,
    models: List<String>,
    workspace: String,
    dark: Boolean,
    onModel: (String) -> Unit,
    onApiKey: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    var modelSheet by remember { mutableStateOf(false) }
    var keyDialog by remember { mutableStateOf(false) }
    var keyText by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .background(D.bg)
            .padding(horizontal = D.gutter)
    ) {
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(D.avatar)) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).border(1.dp, D.border, CircleShape).testTag("settings-back").clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) { ChevronLeft(D.ink) }
            Text(
                "Settings",
                color = D.ink,
                fontSize = D.tBody,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Spacer(Modifier.height(D.gapXl))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(86.dp).clip(CircleShape).background(D.surface).border(1.dp, D.border, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (userName.isBlank()) "·" else userName.take(1).uppercase(),
                    color = D.ink,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.height(D.gapS))
            Text(
                if (userName.isBlank()) "This device" else userName,
                color = D.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text("Signed in with an invite code", color = D.ink3, fontSize = 12.sp)
        }
        Spacer(Modifier.height(D.gapL))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(D.rCard))
                .background(D.surface)
        ) {
            SettingRow("Model", model) { modelSheet = true }
            Divider()
            SettingRow("API key", if (apiKeySet) "Saved" else "Create") { keyDialog = true }
            Divider()
            SettingRow("Appearance", if (dark) "Dark" else "Light") { onToggleTheme() }
            if (workspace.isNotBlank()) {
                Divider()
                SettingRow("Workspace", workspace, mono = true) { }
            }
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .fillMaxWidth()
                .height(D.buttonH)
                .clip(RoundedCornerShape(D.rButton))
                .border(1.dp, D.border, RoundedCornerShape(D.rButton))
                .testTag("sign-out")
                .clickable { onSignOut() },
            contentAlignment = Alignment.Center,
        ) { Text("Sign out", color = D.signOutLabel, fontSize = D.tBody) }
        // The frame leaves 25px under the button; the window already adds the navigation inset.
        Spacer(Modifier.height(8.dp))
    }

    if (modelSheet) {
        AlertDialog(
            onDismissRequest = { modelSheet = false },
            containerColor = D.surface,
            title = { Text("Model", color = D.ink, fontSize = D.tBody, fontWeight = FontWeight.Medium) },
            text = {
                Column {
                    (if (models.isEmpty()) SHELL_MODELS else models).forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().height(44.dp).clickable { modelSheet = false; onModel(m) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(m, color = if (m == model) D.ink else D.ink2, fontSize = D.tBody)
                            Spacer(Modifier.weight(1f))
                            if (m == model) Text("✓", color = D.ink, fontSize = D.tBody)
                        }
                    }
                }
            },
            confirmButton = {
                Text("Close", color = D.ink2, fontSize = D.tBody, modifier = Modifier.clickable { modelSheet = false }.padding(8.dp))
            },
        )
    }

    if (keyDialog) {
        AlertDialog(
            onDismissRequest = { keyDialog = false },
            containerColor = D.surface,
            title = { Text("API key", color = D.ink, fontSize = D.tBody, fontWeight = FontWeight.Medium) },
            text = {
                Column {
                    Text("Paste a key, or leave it empty and this device gets its own.", color = D.ink2, fontSize = D.tLabel)
                    Spacer(Modifier.height(D.gapS))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(D.composerH)
                            .clip(RoundedCornerShape(D.rField))
                            .background(D.bg)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (keyText.isEmpty()) Text("sk-...", color = D.placeholder, fontSize = D.tBody)
                        BasicTextField(
                            value = keyText,
                            onValueChange = { keyText = it },
                            textStyle = TextStyle(color = D.ink, fontSize = D.tBody),
                            cursorBrush = SolidColor(D.ink),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                Text(
                    "Save",
                    color = D.ink,
                    fontSize = D.tBody,
                    modifier = Modifier.clickable { keyDialog = false; onApiKey(keyText.trim()) }.padding(8.dp),
                )
            },
            dismissButton = {
                Text("Cancel", color = D.ink2, fontSize = D.tBody, modifier = Modifier.clickable { keyDialog = false }.padding(8.dp))
            },
        )
    }
}

@Composable
private fun SettingRow(label: String, value: String, mono: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(D.rowH).clickable { onClick() }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = D.ink, fontSize = D.tBody)
        Spacer(Modifier.weight(1f))
        Text(
            value,
            color = D.ink2,
            fontSize = if (mono) 11.sp else D.tBody,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 210.dp),
        )
        Spacer(Modifier.width(D.gapXs))
        ChevronRight(D.ink3)
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(D.divider))
}
