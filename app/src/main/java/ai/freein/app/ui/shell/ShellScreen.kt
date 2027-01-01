package ai.freein.app.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ai.freein.app.ui.ChatScreen
import ai.freein.app.ui.ChatViewModel
import kotlinx.coroutines.launch

/**
 * How this account actually got in. The app has two doors - an invite code and an API key - and the
 * settings page says which one was used instead of claiming a sign-in the app cannot perform.
 */
private fun signInMethod(invite: String, apiKey: String): String = when {
    apiKey.isNotBlank() -> "Signed in with an API key"
    invite.isNotBlank() -> "Signed in with an invite code"
    else -> "Not signed in"
}

/**
 * The app's shell, as drawn in the Figma file. Home, Chat and Settings exist so far; the recent
 * chats sheet and the six-box invite screen follow.
 */
@Composable
fun ShellScreen(
    vm: ChatViewModel,
    userName: String,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onSignOut: () -> Unit,
) {
    var surface by rememberSaveable { mutableStateOf("home") }
    // Google sign-in lives here rather than in the settings screen because the claim is a suspend
    // call that changes the app's own settings, and the person has to see the outcome on the row
    // they pressed - including which reason a refusal gave.
    val context = androidx.compose.ui.platform.LocalContext.current
    val googleScope = androidx.compose.runtime.rememberCoroutineScope()
    var googleBusy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var googleError by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    // Chat and Settings are surfaces of this screen, not activities, so without this a system back
    // press closed the app from the middle of a conversation.
    BackHandler(enabled = surface != "home") { surface = "home" }
    val state by vm.state.collectAsState()
    // The name comes from the settings the view model holds, not from the copy this screen was
    // built with: a display name saved in Settings has to show up here without a restart, and the
    // value passed in is only the one the app started with.
    val shownName = state.settings.name.ifBlank { userName }
    // Home, chat and settings arrive rather than appear: the new surface fades in over 170ms while
    // rising a few dp, and the old one fades out under it in 120ms. Shorter than the wait a person
    // notices, and it never moves a control they are about to press - the header stays where it was.
    AnimatedContent(
        targetState = surface,
        transitionSpec = {
            (fadeIn(tween(170)) + slideInVertically(tween(170)) { full -> full / 90 })
                .togetherWith(fadeOut(tween(120)) + slideOutVertically(tween(120)) { full -> -full / 120 })
        },
        label = "shell",
    ) { s ->
        when (s) {
            "chat" -> ChatScreen(
                vm,
                dark = dark,
                onToggleTheme = onToggleTheme,
                onBack = { surface = "home" },
            )
            "settings" -> SettingsScreen(
                userName = shownName,
                signInMethod = signInMethod(state.settings.invite, state.settings.apiKey),
                invite = state.settings.invite,
                baseUrl = state.settings.baseUrl,
                autoApprove = state.settings.autoApprove,
                askWrite = state.settings.askWrite,
                askShell = state.settings.askShell,
                onAutoApprove = { on -> vm.updateSettings(state.settings.copy(autoApprove = on)) },
                onAskWrite = { on -> vm.updateSettings(state.settings.copy(askWrite = on)) },
                onAskShell = { on -> vm.updateSettings(state.settings.copy(askShell = on)) },
                sessionToken = state.settings.sessionToken,
                googleEmail = state.settings.email,
                googleAvailable = ai.freein.app.BuildConfig.GOOGLE_SERVER_CLIENT_ID.isNotBlank(),
                googleBusy = googleBusy,
                googleError = googleError,
                onGoogleSignIn = {
                    if (!googleBusy) {
                        googleBusy = true
                        googleError = null
                        googleScope.launch {
                            when (val outcome = ai.freein.app.ui.googleIdToken(
                                context,
                                ai.freein.app.BuildConfig.GOOGLE_SERVER_CLIENT_ID,
                            )) {
                                is ai.freein.app.ui.GoogleOutcome.Token -> {
                                    // The code goes with the token the first time: the server spends
                                    // it there and binds it to the Google subject. After that the
                                    // token alone is enough and no code is spent.
                                    when (val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        ai.freein.app.ui.claim(
                                            state.settings.baseUrl,
                                            state.settings.invite,
                                            outcome.idToken,
                                        )
                                    }) {
                                        is ai.freein.app.ui.Claim.Ok -> {
                                            vm.updateSettings(
                                                state.settings.copy(
                                                    sessionToken = result.token.ifBlank { state.settings.sessionToken },
                                                    email = result.email,
                                                ),
                                            )
                                            googleError = if (result.email.isBlank()) {
                                                // The claim took the token but did not name the account.
                                                // Saying "signed in" without the email would be a claim
                                                // the screen cannot back up.
                                                "freein accepted the sign-in but did not say which account."
                                            } else {
                                                null
                                            }
                                        }
                                        is ai.freein.app.ui.Claim.Rejected -> googleError = result.message
                                        is ai.freein.app.ui.Claim.Unreachable -> googleError = result.message
                                    }
                                }
                                is ai.freein.app.ui.GoogleOutcome.Unavailable -> googleError = outcome.message
                                is ai.freein.app.ui.GoogleOutcome.Failed -> googleError = outcome.message
                                ai.freein.app.ui.GoogleOutcome.Cancelled -> Unit
                            }
                            googleBusy = false
                        }
                    }
                },
                // Deleting signs the device out: the token stays valid on the server, so the local
                // clear is what makes the app stop being signed in.
                onSignedOut = onSignOut,
                // A code entered here is a sign-in, exactly like the door at first launch: the token
                // the claim mints is stored and used for every request after it, and a key the person
                // typed earlier stops being the credential.
                onCode = { code, token ->
                    vm.updateSettings(state.settings.copy(invite = code, sessionToken = token, apiKey = ""))
                },
                model = state.settings.model,
                apiKeySet = state.settings.apiKey.isNotBlank(),
                dark = dark,
                onModel = { m -> vm.updateSettings(state.settings.copy(model = m)) },
                onApiKey = { k -> vm.updateSettings(state.settings.copy(apiKey = k)) },
                onName = { n -> vm.updateSettings(state.settings.copy(name = n)) },
                onToggleTheme = onToggleTheme,
                onSignOut = onSignOut,
                onBack = { surface = "home" },
            )
            else -> HomeScreen(
                userName = shownName,
                onSend = { text ->
                    val busy = state.running
                    if (!busy) vm.send(text)
                    // Either way the person ends up looking at the conversation: if a turn is
                    // already running, the answer they are waiting for is here, and their words
                    // are still in the composer for when it finishes.
                    surface = "chat"
                    !busy
                },
                onOpenSettings = { surface = "settings" },
                recent = state.recent,
                onOpenThread = { id ->
                    vm.openThread(id)
                    surface = "chat"
                },
            )
        }
    }
}
