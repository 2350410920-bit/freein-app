package ai.freein.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import ai.freein.app.ui.ChatScreen
import ai.freein.app.ui.ChatViewModel

class MainActivity : ComponentActivity() {

    private val vm: ChatViewModel by viewModels {
        ChatViewModel.factory(
            application = application,
            baseUrl = intent.getStringExtra(EXTRA_BASE_URL),
            apiKey = intent.getStringExtra(EXTRA_API_KEY),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ChatScreen(vm)
            }
        }
    }

    companion object {
        const val EXTRA_BASE_URL = "freein.baseUrl"
        const val EXTRA_API_KEY = "freein.apiKey"
    }
}
