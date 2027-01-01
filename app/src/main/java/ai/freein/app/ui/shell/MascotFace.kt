package ai.freein.app.ui.shell

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp

/**
 * The mascot's face, drawn rather than assembled from shapes so the eyes can move: the design gives
 * the whole thing in a 144-unit square, and every number below is that square's, scaled to whatever
 * size the caller asks for.
 *
 * Body: a circle of radius 72. Idle eyes: two 21x34 rounded rectangles, corner radius 10.5, at
 * x=41 and x=82, y=47. Happy eyes: "M41 70Q51.5 53 62 70 M82 70Q92.5 53 103 70", stroke 8, round
 * caps. Surprised: circles of radius 13 at (51.5, 64) and (92.5, 64).
 */
enum class Mood { Idle, Happy, Surprised, Dozing }

/** The face's colour follows its state; nothing else in the app is coloured. */
fun faceColour(mood: Mood): Color = when (mood) {
    Mood.Idle -> D.faceIdle
    Mood.Happy -> D.faceHappy
    Mood.Surprised -> D.faceSurprised
    Mood.Dozing -> D.faceDozing
}

private const val UNITS = 144f

@Composable
fun MascotFace(
    size: Dp,
    modifier: Modifier = Modifier,
    mood: Mood = Mood.Idle,
    eyeDx: Float = 0f,
    eyeDy: Float = 0f,
    blinking: Boolean = false,
    disc: Color = faceColour(mood),
    ink: Color = D.bg,
) {
    // The size is applied here, not left to the caller: a Canvas with no size of its own measures to
    // nothing, which is how the home avatar drew an empty ring instead of the face.
    Canvas(modifier = modifier.size(size)) {
        val side = this.size.minDimension
        val u = side / UNITS
        translate((this.size.width - side) / 2f, (this.size.height - side) / 2f) {
            drawCircle(color = disc, radius = 72f * u, center = Offset(72f * u, 72f * u))
            when (mood) {
                Mood.Happy -> drawHappyEyes(u, ink, eyeDx, eyeDy)
                Mood.Surprised -> drawSurprisedEyes(u, ink, eyeDx, eyeDy)
                Mood.Dozing -> drawDozingEyes(u, ink, eyeDx)
                Mood.Idle -> if (blinking) drawBlinkEyes(u, ink, eyeDx, eyeDy) else drawIdleEyes(u, ink, eyeDx, eyeDy)
            }
        }
    }
}

private fun DrawScope.drawIdleEyes(u: Float, ink: Color, dx: Float, dy: Float) {
    // The eyes slide as a pair: the design moves them by up to 12 units with the typed length, so
    // the offset is applied to both and never to one of them.
    for (x in floatArrayOf(41f, 82f)) {
        drawRoundRect(
            color = ink,
            topLeft = Offset((x + dx) * u, (47f + dy) * u),
            size = Size(21f * u, 34f * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.5f * u, 10.5f * u),
        )
    }
}

/** A blink is the same eyes, flattened: 150 ms every 4.6 s, which reads as a blink and not a tic. */
private fun DrawScope.drawBlinkEyes(u: Float, ink: Color, dx: Float, dy: Float) {
    for (x in floatArrayOf(41f, 82f)) {
        drawRoundRect(
            color = ink,
            topLeft = Offset((x + dx) * u, (62f + dy) * u),
            size = Size(21f * u, 4f * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u, 2f * u),
        )
    }
}

private fun DrawScope.drawHappyEyes(u: Float, ink: Color, dx: Float, dy: Float) {
    val path = Path().apply {
        moveTo((41f + dx) * u, (70f + dy) * u)
        quadraticBezierTo((51.5f + dx) * u, (53f + dy) * u, (62f + dx) * u, (70f + dy) * u)
        moveTo((82f + dx) * u, (70f + dy) * u)
        quadraticBezierTo((92.5f + dx) * u, (53f + dy) * u, (103f + dx) * u, (70f + dy) * u)
    }
    drawPath(
        path = path,
        color = ink,
        style = Stroke(width = 8f * u, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawSurprisedEyes(u: Float, ink: Color, dx: Float, dy: Float) {
    drawCircle(color = ink, radius = 13f * u, center = Offset((51.5f + dx) * u, (64f + dy) * u))
    drawCircle(color = ink, radius = 13f * u, center = Offset((92.5f + dx) * u, (64f + dy) * u))
}

/** Asleep: two flat lines where the eyes were. */
private fun DrawScope.drawDozingEyes(u: Float, ink: Color, dx: Float) {
    for (x in floatArrayOf(41f, 82f)) {
        drawLine(
            color = ink,
            start = Offset((x + dx) * u, 64f * u),
            end = Offset((x + 21f + dx) * u, 64f * u),
            strokeWidth = 5f * u,
            cap = StrokeCap.Round,
        )
    }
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

/** A blink every 4.6 s, open for all but 150 ms of it. */
@Composable
fun rememberBlink(enabled: Boolean): State<Boolean> {
    if (!enabled) return remember { androidx.compose.runtime.mutableStateOf(false) }
    val transition = rememberInfiniteTransition(label = "blink")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 4600
                0f at 0
                0f at 4400
                1f at 4460
                1f at 4540
                0f at 4600
            },
            repeatMode = RepeatMode.Restart,
        ),
        label = "blinkT",
    )
    return remember(t) { androidx.compose.runtime.mutableStateOf(t > 0.5f) }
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
