package ai.freein.app.ui.shell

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
                userName = "",
                model = state.settings.model,
                // The endpoint's own list, the same one the chat's picker shows. The hardcoded four
                // disagreed with it and listed freein-coder as a peer when it is an alias.
                models = state.models.map { it.label ?: it.id },
                apiKeySet = state.settings.apiKey.isNotBlank(),
                workspace = state.workspacePath,
                dark = dark,
                onModel = { m -> vm.updateSettings(state.settings.copy(model = m)) },
                onApiKey = { k -> vm.updateSettings(state.settings.copy(apiKey = k)) },
                onToggleTheme = onToggleTheme,
                onSignOut = onSignOut,
                onBack = { surface = "home" },
            )
            else -> HomeScreen(
                userName = "",
                onSend = { text ->
                    vm.send(text)
                    surface = "chat"
                },
                onOpenConsole = onOpenConsole,
                onOpenSettings = { surface = "settings" },
                onOpenRecent = { surface = "chat" },
                // The app keeps one conversation in memory, so Recent lists that one - the first
                // thing the person asked. An empty list here is why the sheet could never show a row.
                recentTitles = state.messages
                    .firstOrNull { it.role == "user" }
                    ?.text
                    ?.trim()
                    ?.take(48)
                    ?.let { listOf(it) }
                    ?: emptyList(),
            )
        }
    }
}
