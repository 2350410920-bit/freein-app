package ai.freein.app

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import ai.freein.app.ui.ChatViewModel
import ai.freein.app.ui.FreeinTheme
import ai.freein.app.ui.InviteGate
import ai.freein.app.ui.shell.ShellScreen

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
        // The pages draw their own background to the edges of the screen. Without this the window
        // is inset and a sheet at the bottom stops above the navigation bar, leaving a strip of
        // the window's own colour under it. Each screen takes the insets it needs instead.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // A preview of the typing indicator, for capturing the motion: an infinite animation does
        // not advance under the test clock, so a Compose test can only photograph one phase. This
        // path draws the real composable in the real app and exits immediately, so a device can
        // record or screencap it. Debug builds only, and nothing else in the app can reach it.
        val typingPreview = BuildConfig.DEBUG && intent.getBooleanExtra("typingPreview", false)
        // The login page's mascot picks a behaviour every few seconds with a random gap, which no
        // test clock can drive and no single frame can show. This path draws the real screen in the
        // real app so a device can photograph the sequence. Debug builds only.
        val loginPreview = BuildConfig.DEBUG && intent.getBooleanExtra("loginPreview", false)
        // Debug only: play one mascot scene (fall, greet, walk) a second after the page opens, so a
        // capture run can photograph something that normally happens every few minutes.
        val loginScene = if (BuildConfig.DEBUG) intent.getStringExtra("loginScene") else null
        // Debug only: put the page in the state a real one would be in - a sign-in that is waiting,
        // or one that just failed - so the mascot's reaction to it can be photographed.
        val loginBusy = BuildConfig.DEBUG && intent.getBooleanExtra("loginBusy", false)
        val loginError = if (BuildConfig.DEBUG) intent.getStringExtra("loginError") else null
        setContent {
            if (loginPreview) {
                FreeinTheme(dark = true) {
                    ai.freein.app.ui.shell.LoginScreen(busy = loginBusy, error = loginError, onGoogle = {}, scene = loginScene)
                }
                return@setContent
            }
            if (typingPreview) {
                ai.freein.app.ui.shell.TypingPreview()
                return@setContent
            }
            var dark by rememberSaveable { mutableStateOf(true) }
            var settings by remember { mutableStateOf(store.load()) }
            // The bars are transparent over our own background, so their icons have to follow the
            // app's theme rather than the system's: the app opens dark whatever the phone is set to.
            val view = LocalView.current
            SideEffect {
                val window = (view.context as Activity).window
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            FreeinTheme(dark = dark) {
                Crossfade(targetState = settings.sessionToken.isNotBlank(), label = "door") { hasCode ->
                    if (!hasCode) {
                        // No code, no entry. Nothing else in the app is reachable until the
                        // server has accepted one.
                        InviteGate(
                            baseUrl = settings.baseUrl,
                            // A code someone used before travels with the Google sign-in, so the
                            // account lands on the install they already have.
                            heldCode = settings.invite,
                            onAccepted = { code, token, name ->
                                val next = settings.copy(
                                    invite = code.ifBlank { settings.invite },
                                    sessionToken = token,
                                    name = name,
                                )
                                store.save(next)
                                settings = next
                            },
                        )
                    } else {
                        // One surface. The operator console used to be reachable from here. It is
                        // not part of what a person handed an invite code gets, so the screen, its
                        // menu row and the page it opened are gone from this app; the server side
                        // of that removal is a separate change.
                        ShellScreen(
                            vm = vm,
                            userName = settings.name,
                            dark = dark,
                            onToggleTheme = { dark = !dark },
                            onSignOut = {
                                val next = settings.copy(invite = "", apiKey = "", name = "", sessionToken = "")
                                store.save(next)
                                settings = next
                            },
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_BASE_URL = "freein.baseUrl"
        const val EXTRA_API_KEY = "freein.apiKey"
    }
}
