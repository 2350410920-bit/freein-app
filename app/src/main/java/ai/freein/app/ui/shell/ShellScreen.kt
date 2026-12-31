package ai.freein.app.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ai.freein.app.ui.ChatScreen
import ai.freein.app.ui.ChatViewModel

/**
 * The app's shell, as drawn in the Figma file. Home, Chat and Settings exist so far; the recent
 * chats sheet and the six-box invite screen follow. The native console is not in the design and is
 * not restyled by it, but it stays reachable from the Home menu so nothing that worked became
 * unreachable.
 */
@Composable
fun ShellScreen(
    vm: ChatViewModel,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onOpenConsole: () -> Unit,
    onSignOut: () -> Unit,
) {
    var surface by rememberSaveable { mutableStateOf("home") }
    // Chat and Settings are surfaces of this screen, not activities, so without this a system back
    // press closed the app from the middle of a conversation.
    BackHandler(enabled = surface != "home") { surface = "home" }
    val state by vm.state.collectAsState()
    Crossfade(targetState = surface, label = "shell") { s ->
        when (s) {
            "chat" -> ChatScreen(
                vm,
                dark = dark,
                onToggleTheme = onToggleTheme,
                onOpenBot = onOpenConsole,
                onBack = { surface = "home" },
            )
            "settings" -> SettingsScreen(
                userName = "Ash",
                model = state.settings.model,
                apiKeySet = state.settings.apiKey.isNotBlank(),
                dark = dark,
                onModel = { m -> vm.updateSettings(state.settings.copy(model = m)) },
                onApiKey = { k -> vm.updateSettings(state.settings.copy(apiKey = k)) },
                onToggleTheme = onToggleTheme,
                onSignOut = onSignOut,
                onBack = { surface = "home" },
            )
            else -> HomeScreen(
                userName = "Ash",
                onSend = { text ->
                    val busy = state.running
                    if (!busy) vm.send(text)
                    // Either way the person ends up looking at the conversation: if a turn is
                    // already running, the answer they are waiting for is here, and their words
                    // are still in the composer for when it finishes.
                    surface = "chat"
                    !busy
                },
                onOpenConsole = onOpenConsole,
                onOpenSettings = { surface = "settings" },
                onOpenRecent = { surface = "chat" },
                recentTitles = emptyList(),
            )
        }
    }
}
