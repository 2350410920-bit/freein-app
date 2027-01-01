package ai.freein.app.ui.shell

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp

/** The four moods the shell asks for. Mochi's own art has five states; [toMochiState] maps these. */
enum class Mood { Idle, Happy, Surprised, Dozing }

/**
 * The shell's face. The drawing is [Mochi]'s now - one implementation, one set of paths - and this
 * keeps the signature the shell's call sites were written against.
 *
 * [blinking] is accepted and ignored: the pose owns the blink, and [MochiAnimated] drives it. The
 * parameter stays because call sites still pass it; a caller that wants a still face should turn
 * motion off, not set a blink flag.
 */
@Composable
fun MascotFace(
    size: Dp,
    modifier: Modifier = Modifier,
    mood: Mood = Mood.Idle,
    blinking: Boolean = false,
    disc: Color = MochiArt.Paper,
    ink: Color = MochiArt.Ink,
) {
    Mochi(size = size, state = mood.toMochiState(), modifier = modifier, disc = disc, ink = ink)
}

/**
 * The phone's own "Remove animations" setting, which Android exposes as a zero animator duration
 * scale. When it is off, nothing on this screen moves: no blink, no float, no orbit.
 */
@Composable
fun animationsAllowed(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

/** Up and down 8 dp over five seconds, a half cycle each way. */
@Composable
fun rememberFloat(enabled: Boolean): State<Float> {
    if (!enabled) return remember { androidx.compose.runtime.mutableStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "float")
    return transition.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2500, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "floatT",
    )
}

/** The orbit dots go round once every thirty seconds. */
@Composable
fun rememberOrbit(enabled: Boolean): State<Float> {
    if (!enabled) return remember { androidx.compose.runtime.mutableStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "orbit")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 30000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbitT",
    )
}
