package ai.freein.app.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * The mascot as the frames draw it: a white disc with two eyes, inside a ringed block with two
 * orbit dots. Measured off frame 3: block 243px across, disc 91px; the invite frame draws the same
 * mark smaller, at 150px with an 86px disc.
 *
 * Everything that moves lives here: the float, the blink and the orbit. The face itself is drawn by
 * [MascotFace] in the design's own 144-unit geometry so the eyes can change shape and slide; the
 * rings and dots are decoration around it and stop when the phone's animations are off.
 */
@Composable
fun MascotMark(
    block: Dp = D.mascot,
    disc: Dp = D.mascotDisc,
    rings: Boolean = true,
    mood: Mood = Mood.Idle,
    scale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val motion = animationsAllowed()
    val float by rememberFloat(motion)
    val orbit by rememberOrbit(motion)
    Box(
        modifier.size(block).offset(y = float.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (rings) {
            Box(Modifier.size(block).clip(CircleShape).border(1.dp, D.ring, CircleShape))
            Box(Modifier.size(block * 0.66f).clip(CircleShape).border(1.dp, D.ring, CircleShape))
            Canvas(Modifier.size(block)) {
                val side = size.minDimension
                val centre = Offset(side / 2f, side / 2f)
                val a = Math.toRadians(orbit.toDouble())
                val c = cos(a).toFloat()
                val s = sin(a).toFloat()
                fun dot(x: Float, y: Float, radius: Float, color: Color) {
                    val px = centre.x + (x * c - y * s)
                    val py = centre.y + (x * s + y * c)
                    drawCircle(color = color, radius = radius, center = Offset(px, py))
                }
                dot(0.22f * side, 0.11f * side, 2.5.dp.toPx(), D.ink2)
                dot(-0.26f * side, -0.17f * side, 2.dp.toPx(), D.ink3)
            }
        }
        // The face animates on the shell: breathing, a glance and a blink come from the pose, and
        // the same reduced-motion gate that stops the rings stops them.
        MochiAnimated(
            size = disc,
            state = mood.toMochiState(),
            motionEnabled = motion,
            showOutline = false,
            modifier = Modifier.size(disc).graphicsLayer(scaleX = scale, scaleY = scale),
        )
    }
}
