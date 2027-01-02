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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import ai.freein.app.ui.claim
import ai.freein.app.ui.Claim
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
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

/**
 * The models the freein endpoint answers to. Only what /v1/models serves: the gateway refuses a
 * retired id outright, so offering one here hands a person a model that answers with an error.
 */
val SHELL_MODELS = listOf("auto")

/**
 * Frame "5 - Settings": back, title, the signed-in avatar and name, one card of rows and the
 * sign-out button below it. A row's value is always the truth about what is saved right now.
 */
@Composable
fun SettingsScreen(
    userName: String,
    signInMethod: String,
    invite: String,
    model: String,
    apiKeySet: Boolean,
    dark: Boolean,
    baseUrl: String,
    autoApprove: Boolean,
    askWrite: Boolean,
    askShell: Boolean,
    soundOn: Boolean,
    sessionToken: String,
    onSignedOut: () -> Unit,
    googleAvailable: Boolean,
    googleEmail: String,
    googleBusy: Boolean,
    googleError: String?,
    onGoogleSignIn: () -> Unit,
    onAutoApprove: (Boolean) -> Unit,
    onAskWrite: (Boolean) -> Unit,
    onAskShell: (Boolean) -> Unit,
    onSound: (Boolean) -> Unit,
    onCode: (code: String, token: String) -> Unit,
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
    var codeDialog by remember { mutableStateOf(false) }
    var codeText by remember { mutableStateOf("") }
    var codeBusy by remember { mutableStateOf(false) }
    var codeError by remember { mutableStateOf<String?>(null) }
    val codeScope = rememberCoroutineScope()
    var nameDialog by remember { mutableStateOf(false) }
    var nameText by remember { mutableStateOf(userName) }
    // Deleting is one confirmation and then a completion screen that says what went. The dialog
    // cannot be dismissed by tapping outside it: the counts are the only honest statement of what
    // was deleted, and they should not disappear under a stray tap.
    var deleteOpen by remember { mutableStateOf(false) }
    var deleteBusy by remember { mutableStateOf(false) }
    var deleteSummary by remember { mutableStateOf<String?>(null) }
    var deleteAccount by remember { mutableStateOf<String?>(null) }
    var deleteAccountCode by remember { mutableStateOf("none") }
    var deleteReceipt by remember { mutableStateOf("") }
    var deleteError by remember { mutableStateOf<String?>(null) }
    val deleteScope = rememberCoroutineScope()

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
            // The account behind this session. The invite code is still the way in; this is how
            // freein knows whose conversation it is holding, and the email is the claim's own word
            // for it. A person who never signs in sees nothing here and loses nothing. A build with
            // no audience configured does not show the row at all: a control that cannot work is
            // worse than no control.
            if (googleAvailable) SettingRow(
                "Google account",
                when {
                    googleEmail.isNotBlank() -> googleEmail
                    googleBusy -> "Signing in..."
                    else -> "Not signed in"
                },
                tag = "settings-google",
            ) {
                if (!googleBusy) onGoogleSignIn()
            }
            googleError?.let { message ->
                Text(
                    message,
                    color = D.ink2,
                    fontSize = D.tLabel,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).testTag("settings-google-error"),
                )
            }
            Divider()
            SettingRow("Model", model, tag = "settings-model") { modelSheet = true }
            Divider()
            // The door this person came through, and the way back in when the session behind it has
            // expired. It used to be nowhere in this screen: a person whose session lapsed had an
            // API key field to type into and no way to enter the code they already had, so their
            // next message failed the same way every time with nothing they could do about it.
            SettingRow("Invite code", if (invite.isBlank()) "Not set" else "Saved", tag = "settings-code") {
                codeText = ""
                codeError = null
                codeDialog = true
            }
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
            Divider()
            // The door out of the account, not just out of the app. Sign out above leaves
            // everything freein keeps where it is; this is the row that takes it away.
            SettingRow("Delete my data", "Permanently", tag = "settings-delete") {
                deleteSummary = null
                deleteAccount = null
                deleteReceipt = ""
                deleteError = null
                deleteOpen = true
            }
            Divider()
            // Tools run as the task runs. Asking before each step is the safe default for a
            // stranger's code, but this app runs the person's own work in their own workspace,
            // and a dialog per file write is a dialog per step of everything. So: steps run, and
            // the two rows underneath are how to get the questions back for the two kinds of step
            // that change something.
            SettingRow(
                "Auto-approve tool steps",
                if (autoApprove) "On" else "Off",
                tag = "settings-auto-approve",
            ) { onAutoApprove(!autoApprove) }
            if (autoApprove) {
                Divider()
                SettingRow(
                    "Ask before writing files",
                    if (askWrite) "On" else "Off",
                    tag = "settings-ask-write",
                ) { onAskWrite(!askWrite) }
                Divider()
                SettingRow(
                    "Ask before running commands",
                    if (askShell) "On" else "Off",
                    tag = "settings-ask-shell",
                ) { onAskShell(!askShell) }
            }
            // Outside the auto-approve block on purpose: whether the character has a voice is not
            // part of how tools are approved, and it is the first thing to look for when the
            // sounds are not wanted.
            Divider()
            SettingRow(
                "Character sounds",
                if (soundOn) "On" else "Off",
                tag = "settings-sound",
            ) { onSound(!soundOn) }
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

    if (codeDialog) {
        AlertDialog(
            onDismissRequest = { codeDialog = false },
            containerColor = D.surface,
            title = { Text("Invite code", color = D.ink, fontSize = D.tBody, fontWeight = FontWeight.Medium) },
            text = {
                Column {
                    Text(
                        "Six characters, from whoever invited you. Entering it here signs this phone in again.",
                        color = D.ink2, fontSize = D.tLabel,
                    )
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
                        if (codeText.isEmpty()) Text("ABC123", color = D.placeholder, fontSize = D.tBody)
                        BasicTextField(
                            value = codeText,
                            onValueChange = { codeText = it.uppercase().take(6); codeError = null },
                            textStyle = TextStyle(color = D.ink, fontSize = D.tBody, fontFamily = Manrope),
                            cursorBrush = SolidColor(D.ink),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("settings-code-field"),
                        )
                    }
                    // The outcome is one of two things and it is always said: the code was taken and
                    // the token it minted is saved, or the server refused it in its own words. There
                    // is no third state where the person types a code and nothing happens.
                    codeError?.let {
                        Spacer(Modifier.height(D.gapS))
                        Text(it, color = D.ink, fontSize = D.tLabel, modifier = Modifier.testTag("settings-code-error"))
                    }
                }
            },
            confirmButton = {
                Text(
                    if (codeBusy) "Checking..." else "Save",
                    color = if (codeText.length == 6 && !codeBusy) D.ink else D.disabledLabel,
                    fontSize = D.tBody,
                    modifier = Modifier
                        .testTag("settings-code-save")
                        .clickable(enabled = codeText.length == 6 && !codeBusy) {
                            codeBusy = true
                            codeError = null
                            val code = codeText.trim().uppercase()
                            codeScope.launch {
                                val result = withContext(Dispatchers.IO) { claim(baseUrl, code) }
                                codeBusy = false
                                when (result) {
                                    is Claim.Ok -> {
                                        if (result.token.isBlank()) {
                                            codeError = "That code was accepted but no session came back. Try again."
                                        } else {
                                            onCode(code, result.token)
                                            codeDialog = false
                                        }
                                    }
                                    is Claim.Rejected -> codeError = result.message
                                    is Claim.Unreachable -> codeError = result.message
                                }
                            }
                        }
                        .padding(8.dp),
                )
            },
            dismissButton = {
                Text("Cancel", color = D.ink2, fontSize = D.tBody, modifier = Modifier.clickable { codeDialog = false }.padding(8.dp))
            },
        )
    }

    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { if (!deleteBusy && deleteSummary == null) deleteOpen = false },
            containerColor = D.surface,
            title = { Text("Delete your data", color = D.ink, fontSize = D.tBody, fontWeight = FontWeight.Medium) },
            text = {
                Column {
                    when {
                        deleteBusy -> Text("Deleting...", color = D.ink2, fontSize = D.tLabel)
                        deleteSummary != null -> {
                            Text(deleteSummary!!, color = D.ink, fontSize = D.tBody)
                            deleteAccount?.let { line ->
                                Spacer(Modifier.height(D.gapXs))
                                Text(line, color = D.ink2, fontSize = D.tLabel)
                            }
                            if (deleteReceipt.isNotBlank()) {
                                Spacer(Modifier.height(D.gapXs))
                                Text(
                                    "Receipt $deleteReceipt",
                                    color = D.ink3,
                                    fontSize = 11.sp,
                                    fontFamily = PlexMono,
                                    modifier = Modifier.testTag("delete-receipt"),
                                )
                            }
                            Spacer(Modifier.height(D.gapS))
                            Text(
                                ai.freein.app.net.signOutNote(deleteAccountCode),
                                color = D.ink2,
                                fontSize = D.tLabel,
                            )
                        }
                        else -> {
                            Text(
                                "This deletes what freein keeps on the server for this sign-in:",
                                color = D.ink2,
                                fontSize = D.tLabel,
                            )
                            Spacer(Modifier.height(D.gapXs))
                            Text("the conversation, the index built from it, the facts saved from it, and the sign-in record", color = D.ink, fontSize = D.tBody)
                            Spacer(Modifier.height(D.gapS))
                            Text("It cannot be undone.", color = D.ink2, fontSize = D.tLabel)
                            deleteError?.let { message ->
                                Spacer(Modifier.height(D.gapS))
                                Text(
                                    message,
                                    color = D.ink,
                                    fontSize = D.tLabel,
                                    modifier = Modifier.testTag("delete-error"),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                when {
                    deleteBusy -> TextButton(onClick = { }, enabled = false) { Text("Deleting...", color = D.ink3) }
                    deleteSummary != null -> TextButton(
                        onClick = {
                            deleteOpen = false
                            onSignedOut()
                        },
                        modifier = Modifier.testTag("delete-done"),
                    ) { Text("Sign out", color = D.ink) }
                    else -> TextButton(
                        onClick = {
                            deleteBusy = true
                            deleteError = null
                            deleteScope.launch {
                                val outcome = ai.freein.app.net.deleteAccount(baseUrl, sessionToken)
                                deleteBusy = false
                                when (outcome) {
                                    is ai.freein.app.net.DeleteOutcome.Done -> {
                                        deleteSummary = ai.freein.app.net.deletedSummary(outcome)
                                        deleteAccount = ai.freein.app.net.accountSummary(outcome.account)
                                        deleteAccountCode = outcome.account
                                        deleteReceipt = outcome.receipt
                                    }
                                    is ai.freein.app.net.DeleteOutcome.Refused -> deleteError = outcome.message
                                    is ai.freein.app.net.DeleteOutcome.Failed -> deleteError = outcome.message
                                }
                            }
                        },
                        modifier = Modifier.testTag("delete-confirm"),
                    ) { Text(if (deleteError == null) "Delete" else "Try again", color = D.ink) }
                }
            },
            dismissButton = {
                if (!deleteBusy && deleteSummary == null) {
                    TextButton(
                        onClick = { deleteOpen = false },
                        modifier = Modifier.testTag("delete-cancel"),
                    ) { Text("Cancel", color = D.ink2) }
                }
            },
        )
    }

    if (keyDialog) {
        AlertDialog(
            onDismissRequest = { keyDialog = false },
            containerColor = D.surface,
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
                        if (keyText.isEmpty()) Text("fi_... or your own provider key", color = D.placeholder, fontSize = D.tBody)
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
            // A six-character code typed into the key field becomes the bearer token and every
            // request is refused - which reads exactly like "the code is bad". Say which field the
            // value belongs in instead of letting the server do the explaining.
            title = {
                Column {
                    Text("API key", color = D.ink, fontSize = D.tBody, fontWeight = FontWeight.Medium)
                    if (keyText.trim().length == 6 && !keyText.trim().startsWith("fi_")) {
                        Text(
                            "That looks like an invite code. Use Invite code above, not this field.",
                            color = D.ink2, fontSize = D.tLabel,
                        )
                    }
                }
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
