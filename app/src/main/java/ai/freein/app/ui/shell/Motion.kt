package ai.freein.app.ui.shell

import ai.freein.app.BuildConfig
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Press feedback: the control gives a little under the finger, then comes back.
 *
 * This exists because the floating chrome has no border. A filled circle on a black page has no
 * edge to light up, so without something moving the first 90ms a tap feels like it may not have
 * registered. The numbers are deliberately small - four percent, ninety milliseconds down and a
 * hundred and forty back, plain tweens with no spring - because the point is confirmation, not
 * play: no bounce, no overshoot, no glow, and nothing that makes the person wait for an animation
 * before the control does its job. The press starts it and the action fires on release, as it
 * always did.
 *
 * The interaction source is the caller's, because it has to be the same one `clickable` is given;
 * a second source would never see the press.
 */
fun Modifier.pressFeedback(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.96f,
): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    // Debug builds say so out loud. A 4% scale on a 48dp circle is two dp, which a still frame can
    // easily miss or race; the log is what proves the state actually changed on the device.
    if (BuildConfig.DEBUG) {
        androidx.compose.runtime.LaunchedEffect(pressed) {
            android.util.Log.d("freein-press", if (pressed) "down" else "up")
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = tween(durationMillis = if (pressed) 90 else 140),
        label = "press",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
