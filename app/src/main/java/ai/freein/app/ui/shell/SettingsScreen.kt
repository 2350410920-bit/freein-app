package ai.freein.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import ai.freein.app.ui.PlexMono
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Manrope

/** The models the freein endpoint answers to. Kept here so the picker never names a model that does not exist. */
val SHELL_MODELS = listOf("freein-coder", "auto", "unlimited", "deepseek-v4.1-flash")

/**
 * Frame "5 - Settings": back, title, the signed-in avatar and name, one card of rows and the
 * sign-out button below it. A row's value is always the truth about what is saved right now.
 */
@Composable
fun SettingsScreen(
    userName: String,
    signInMethod: String,
    model: String,
    apiKeySet: Boolean,
    dark: Boolean,
    onModel: (String) -> Unit,
    onApiKey: (String) -> Unit,
    onName: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    var modelSheet by remember { mutableStateOf(false) }
    var keyDialog by remember { mutableStateOf(false) }
    var keyText by remember { mutableStateOf("") }
    var nameDialog by remember { mutableStateOf(false) }
    var nameText by remember { mutableStateOf(userName) }

    Column(
        Modifier
            .fillMaxSize()
            .background(D.bg)
            .statusBarsPadding()
            // The last row sits under the navigation bar on a short screen, and a row that is
            // half behind the bar is not a row anyone can press. Pad for the bar and let the
            // column scroll rather than clipping the bottom of it.
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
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
                if (userName.isNotBlank()) {
                    Text(userName.take(1).uppercase(), color = D.ink, fontSize = 32.sp, fontWeight = FontWeight.Medium)
                }
            }
            if (userName.isNotBlank()) {
                Spacer(Modifier.height(D.gapS))
                Text(userName, color = D.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
            } else {
                Spacer(Modifier.height(D.gapS))
            }
            // How this account actually got in, from the settings that are saved right now.
            Text(signInMethod, color = D.ink3, fontSize = 12.sp, modifier = Modifier.testTag("settings-method"))
        }
        Spacer(Modifier.height(D.gapL))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(D.rCard))
                .background(D.surface)
        ) {
            SettingRow("Model", model, tag = "settings-model") { modelSheet = true }
            Divider()
            // Optional, and only what the person types: there is no account name to show until a
            // sign-in that can supply one exists.
            SettingRow("Display name", if (userName.isBlank()) "Not set" else userName, tag = "settings-name") {
                nameText = userName
                nameDialog = true
            }
            Divider()
            // A key is not part of the invite journey: someone who came in with a code has the same
            // limits and rights as someone with a key, so there is nothing here to suggest otherwise.
            // The row appears only for a person who already brought their own key.
            if (apiKeySet) {
                SettingRow("API key", "Saved", tag = "settings-key") { keyDialog = true }
                Divider()
            }
            SettingRow("Appearance", if (dark) "Dark" else "Light") { onToggleTheme() }
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .fillMaxWidth()
                .height(D.buttonH)
                .clip(RoundedCornerShape(D.rButton))
                .border(1.dp, D.border, RoundedCornerShape(D.rButton))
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
                    SHELL_MODELS.forEach { m ->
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

    if (nameDialog) {
        AlertDialog(
            onDismissRequest = { nameDialog = false },
            containerColor = D.surface,
            title = { Text("Display name", color = D.ink, fontSize = D.tBody, fontWeight = FontWeight.Medium) },
            text = {
                Column {
                    Text("What the app calls you. Leave it empty for no name.", color = D.ink2, fontSize = D.tLabel)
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
                        if (nameText.isEmpty()) Text("Your name", color = D.placeholder, fontSize = D.tBody)
                        BasicTextField(
                            value = nameText,
                            onValueChange = { nameText = it.take(40) },
                            textStyle = TextStyle(color = D.ink, fontSize = D.tBody, fontFamily = Manrope),
                            cursorBrush = SolidColor(D.ink),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { nameDialog = false; onName(nameText.trim()) }),
                            modifier = Modifier.fillMaxWidth().testTag("name-field"),
                        )
                    }
                }
            },
            confirmButton = {
                Text(
                    "Save",
                    color = D.ink,
                    fontSize = D.tBody,
                    modifier = Modifier
                        .testTag("name-save")
                        .clickable { nameDialog = false; onName(nameText.trim()) }
                        .padding(8.dp),
                )
            },
            dismissButton = {
                Text("Cancel", color = D.ink2, fontSize = D.tBody, modifier = Modifier.clickable { nameDialog = false }.padding(8.dp))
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
                    Text("Paste your key. It is used instead of the invite for requests from this phone.", color = D.ink2, fontSize = D.tLabel)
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
                            textStyle = TextStyle(color = D.ink, fontSize = D.tBody, fontFamily = Manrope),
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
private fun SettingRow(label: String, value: String, mono: Boolean = false, tag: String = "", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(D.rowH).testTag(tag).clickable { onClick() }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = D.ink, fontSize = D.tBody)
        Spacer(Modifier.weight(1f))
        Text(
            value,
            color = D.ink2,
            fontSize = if (mono) 11.sp else D.tBody,
            fontFamily = if (mono) PlexMono else FontFamily.Default,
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
