package ai.freein.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ai.freein.app.ui.ChatScreen
import ai.freein.app.ui.ChatViewModel
import ai.freein.app.ui.FreeinTheme

class MainActivity : ComponentActivity() {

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
            FreeinTheme(dark = dark) {
                ChatScreen(vm, dark = dark, onToggleTheme = { dark = !dark })
            }
        }
    }

    companion object {
        const val EXTRA_BASE_URL = "freein.baseUrl"
        const val EXTRA_API_KEY = "freein.apiKey"
    }
}
