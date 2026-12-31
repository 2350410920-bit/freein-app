package ai.freein.app

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Closes the soft keyboard and waits until it is really gone.
 *
 * On the emulator the IME covers the bottom of the frame, so anything down there - the invite
 * screen's Continue, the composer's send, an approval dialog's buttons - sits under the keyboard
 * and a tap aimed at it lands on a key instead. The test then reads as a hang or as a node that
 * never appeared, and the evening goes into the screen rather than into the tap. That has now
 * cost us the invite flow, the composer and the approval flow.
 *
 * BACK is the reliable way: while the IME is up, Android hands it the key, so the activity never
 * sees it and the screen does not change. The sleep is for the close animation, which
 * [waitForIdle] does not cover because the IME is outside the Compose tree.
 *
 * Call it after typing and before tapping anything near the bottom of the screen.
 */
fun ComposeTestRule.hideKeyboard(settleMs: Long = 800) {
    InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
    waitForIdle()
    Thread.sleep(settleMs)
}
