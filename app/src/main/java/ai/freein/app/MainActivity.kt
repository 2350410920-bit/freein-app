package ai.freein.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ai.freein.app.ui.BotWebScreen
import ai.freein.app.ui.ChatScreen
import ai.freein.app.ui.ChatViewModel
import ai.freein.app.ui.FreeinTheme
import ai.freein.app.ui.InviteGate
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.remember

class MainActivity : ComponentActivity() {

    private val store by lazy { SettingsStore(applicationContext) }

    private val vm: ChatViewModel by viewModels {
        ChatViewModel.factory(
            app = application,
            baseUrl = intent.getStringExtra(EXTRA_BASE_URL),
            apiKey = intent.getStringExtra(EXTRA_API_KEY),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var dark by rememberSaveable { mutableStateOf(true) }
            var settings by remember { mutableStateOf(store.load()) }
            FreeinTheme(dark = dark) {
                Crossfade(targetState = settings.invite.isNotBlank(), label = "door") { hasCode ->
                if (!hasCode) {
                    // No code, no entry. Nothing else in the app is reachable until the
                    // server has accepted one.
                    InviteGate(
                        baseUrl = settings.baseUrl,
                        onAccepted = { code ->
                            val next = settings.copy(invite = code)
                            store.save(next)
                            settings = next
                        },
                    )
                } else {
                    var showBot by rememberSaveable {
                        mutableStateOf(intent.getBooleanExtra(EXTRA_OPEN_BOT, false))
                    }
                    if (showBot) {
                        // The console is the page, not a copy of it. The extra exists so a test
                        // can point the shell at a local server instead of the live site.
                        BotWebScreen(
                            url = intent.getStringExtra(EXTRA_BOT_URL) ?: ai.freein.app.ui.DEFAULT_BOT_URL,
                            onClose = { showBot = false },
                        )
                    } else {
                        ChatScreen(
                            vm,
                            dark = dark,
                            onToggleTheme = { dark = !dark },
                            onOpenBot = { showBot = true },
                        )
                    }
                }
                }
            }
        }
    }

    companion object {
        const val EXTRA_BASE_URL = "freein.baseUrl"
        const val EXTRA_API_KEY = "freein.apiKey"
        const val EXTRA_BOT_URL = "freein.botUrl"
        // Test only: open the shell straight away, for a capture that does not depend on a tap.
        const val EXTRA_OPEN_BOT = "freein.openBot"
    }
}
