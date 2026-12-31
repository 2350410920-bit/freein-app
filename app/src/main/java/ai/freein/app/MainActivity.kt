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
import ai.freein.app.net.ConsoleClient
import ai.freein.app.ui.ChatScreen
import ai.freein.app.ui.ConsoleScreen
import ai.freein.app.ui.ConsoleViewModel
import ai.freein.app.ui.ChatViewModel
import ai.freein.app.ui.FreeinTheme
import ai.freein.app.ui.InviteGate
import ai.freein.app.ui.Mali
import com.koahlabs.android.KoahColorScheme
import com.koahlabs.android.KoahTheme
import com.koahlabs.android.ProvideKoahTheme
import ai.freein.app.ui.shell.ShellScreen
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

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
            // Koah ads inherit the app's light/dark choice and the same face as the answer text.
            ProvideKoahTheme(
                theme = KoahTheme(
                    colorScheme = if (dark) KoahColorScheme.DARK else KoahColorScheme.LIGHT,
                    fontFamily = Mali,
                ),
            ) {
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
                    // chat | console | web. The console is native now; the page stays one tap
                    // away as the fallback until the native one has earned its place.
                    var surface by rememberSaveable {
                        mutableStateOf(
                            when {
                                intent.getBooleanExtra(EXTRA_OPEN_WEB, false) -> "web"
                                intent.getBooleanExtra(EXTRA_OPEN_BOT, false) -> "console"
                                else -> "chat"
                            }
                        )
                    }
                    when (surface) {
                        "console" -> {
                            val console: ConsoleViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        val origin = ConsoleClient.originOf(settings.baseUrl)
                                        println("CONSOLE-BASEURL baseUrl='${settings.baseUrl}' origin='$origin'")
                                        ConsoleViewModel(
                                            client = ConsoleClient(origin),
                                            apiKey = settings.apiKey,
                                            // Loud in the screen too: the console is on the public
                                            // host because the saved address was not usable.
                                            originFallback = origin == ConsoleClient.PUBLIC_HOST &&
                                                !settings.baseUrl.trimEnd('/').removeSuffix("/v1").startsWith("http"),
                                        )
                                    }
                                },
                            )
                            ConsoleScreen(
                                vm = console,
                                autoCode = settings.invite,
                                onOpenWeb = { surface = "web" },
                                onClose = { surface = "home" },
                                onSignedIn = { code ->
                                    val next = settings.copy(invite = code)
                                    store.save(next)
                                    settings = next
                                },
                            )
                        }
                        "web" -> BotWebScreen(
                            url = intent.getStringExtra(EXTRA_BOT_URL) ?: ai.freein.app.ui.DEFAULT_BOT_URL,
                            onClose = { surface = "home" },
                        )
                        else -> ShellScreen(
                            vm = vm,
                            dark = dark,
                            onToggleTheme = { dark = !dark },
                            onOpenConsole = { surface = "console" },
                            onSignOut = {
                                val next = settings.copy(invite = "", apiKey = "")
                                store.save(next)
                                settings = next
                            },
                        )
                    }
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
        // Test only: open the web shell instead of the native console.
        const val EXTRA_OPEN_WEB = "freein.openWeb"
    }
}
