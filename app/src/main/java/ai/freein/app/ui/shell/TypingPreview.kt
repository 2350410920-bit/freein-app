package ai.freein.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ai.freein.app.ui.Freein
import ai.freein.app.ui.TypingDots

/**
 * The typing indicator alone, on the app's own background, for capturing the motion.
 *
 * It exists because a Compose test cannot photograph an infinite animation: the test clock does
 * not advance it, so three screenshots taken through the test harness are three photographs of one
 * phase. This screen is the real composable in the real app, opened by an intent extra from the
 * emulator, so the frames a person judges are frames of the thing that ships.
 */
@Composable
fun TypingPreview() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Freein.colors.bg)
            .padding(16.dp)
            .testTag("typing-preview"),
        // Centred, not pinned to the top: the status bar sits over the top of the screen and its
        // clock drew across the third dot, which cost the capture one of its three measurements.
        contentAlignment = Alignment.Center,
    ) {
        TypingDots()
    }
}
