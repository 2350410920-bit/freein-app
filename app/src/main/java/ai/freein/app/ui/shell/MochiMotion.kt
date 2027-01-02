package ai.freein.app.ui.shell

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Motion for Mochi. Pairs with Mochi.kt; no new geometry, no new paths.
 *
 * The whole animation is one pure function of time, [mochiPose]. Everything that makes it
 * feel alive is inside that function: the breath is a sine, the lift rises on an
 * ease-out-cubic and settles on a damped cosine, the glance leads the body by 90 ms. The
 * animation spec is a plain linear clock, so the drawing is frame-rate independent and
 * matches the preview GIFs frame for frame.
 *
 * Eight channels come out of the pose: translate (tx, ty), rotation, squash (sx, sy), eye
 * offset (eyeDX, eyeDY) and eyelid (eyeOpen). They are applied in ONE transform group that
 * wraps the body, the eyes, the mouth and the catchlights together, so the face can never
 * drift away from the body: there is no second transform on the face and no separately
 * animated origin. The only nested transform is the eye group, which holds the look-around
 * offset and the blink, and it is expressed relative to whatever the body is doing.
 */

/** Below this size the avatar is drawn still: the blink is a flicker on a 5-pixel eye. */
val MOCHI_MOTION_MIN_SIZE: Dp = 40.dp

/** Squash anchor: the base of the body, so the bottom stays planted. */
private const val BASE_Y = 81.6f

/** Rotation pivot: low in the body, 3.6 units above the base. The crown travels, the base does not. */
private const val PIVOT_Y = 78f

private const val TWO_PI = 6.2831855f

/** Eyelid fully shut. Not 0: the eye keeps a line, so a blink reads as a blink and not as a hole. */
private const val EYE_SHUT = 0.12f

data class MochiPose(
    val tx: Float = 0f,
    val ty: Float = 0f,
    val rot: Float = 0f,
    val sx: Float = 1f,
    val sy: Float = 1f,
    val eyeDX: Float = 0f,
    val eyeDY: Float = 0f,
    val eyeOpen: Float = 1f,
    /**
     * Where the catchlight sits relative to the eye. The pupil travels at full offset, the
     * highlight at half of it, so the dot slides inside the eye instead of being painted on it.
     * Always opposite the pupil's offset, and clamped by the eye outline itself.
     */
    val hlDX: Float = 0f,
    val hlDY: Float = 0f,
    /**
     * Which way the body is turned: 0 is square to the viewer, +1 is a full side view to the
     * right, -1 to the left. In between is the three-quarter turn, which is the one the mascot
     * spends most of its time in when it turns at all.
     */
    val turn: Float = 0f,
    /** How far round to the back: 0 keeps the face, 1 has no face at all, just the body. */
    val back: Float = 0f,
)

// ------------------------------------------------------------------ easing

private fun easeOutCubic(u: Float): Float {
    val v = 1f - u
    return 1f - v * v * v
}

private fun easeInOut(u: Float): Float = u * u * (3f - 2f * u)

/** Damped settle: fast out, one small overshoot, then still. Never symmetric with its rise. */
private fun spring(t: Float, amp: Float, tau: Float = 0.22f, freq: Float = 2.6f, phase: Float = 0f): Float =
    if (t < 0f) 0f else amp * exp(-t / tau) * cos(TWO_PI * freq * t + phase)

/** Rise on an ease-out-cubic, then settle with one small dip. Negative = up. */
private fun lift(
    t: Float,
    t0: Float,
    amp: Float,
    rise: Float = 0.16f,
    tau: Float = 0.16f,
    freq: Float = 2.2f,
): Float {
    if (t < t0) return 0f
    val u = t - t0
    if (u < rise) return -amp * easeOutCubic(u / rise)
    val v = u - rise
    return -amp * exp(-v / tau) * cos(TWO_PI * freq * v)
}

/** 1 = open. Closes faster than it opens, over [dur]. */
private fun blinkAt(t: Float, times: FloatArray, dur: Float = 0.13f): Float {
    for (b in times) {
        if (t >= b && t < b + dur) {
            val u = (t - b) / dur
            return if (u < 0.42f) {
                1f - (1f - EYE_SHUT) * easeOutCubic(u / 0.42f)
            } else {
                EYE_SHUT + (1f - EYE_SHUT) * easeOutCubic((u - 0.42f) / 0.58f)
            }
        }
    }
    return 1f
}

private class Glance(
    val t0: Float,
    val dir: Float,
    val hold: Float,
    val outDur: Float,
    val backDur: Float,
)

/** Out on an ease-out, hold, back on an ease-in-out. Returns -1..1. */
private fun glanceCurve(t: Float, events: List<Glance>): Float {
    for (e in events) {
        val a = t - e.t0
        if (a >= 0f && a < e.outDur) return e.dir * easeOutCubic(a / e.outDur)
        if (a >= e.outDur && a < e.outDur + e.hold) return e.dir
        val c = a - e.outDur - e.hold
        if (c >= 0f && c < e.backDur) return e.dir * (1f - easeInOut(c / e.backDur))
    }
    return 0f
}

private val IDLE_GLANCES = listOf(
    Glance(t0 = 0.55f, dir = -1f, hold = 0.75f, outDur = 0.26f, backDur = 0.34f),
    Glance(t0 = 3.30f, dir = 1f, hold = 0.85f, outDur = 0.26f, backDur = 0.36f),
)

// ------------------------------------------------------------------ the pose

/**
 * One frame of motion. [t] is seconds into the state's loop.
 *
 * Amplitudes are capped at 2% of the body so the outline, which is drawn inside the squash,
 * never varies in weight by more than 2% between its axes (0.06 units on a 2.9-unit stroke).
 */
fun mochiPose(t: Float, state: MochiState): MochiPose {
    var tx = 0f
    var ty = 0f
    var rot = 0f
    var sx = 1f
    var sy = 1f
    var edx = 0f
    var edy = 0f
    var eye = 1f

    when (state) {
        MochiState.Idle -> {
            val b = sin(TWO_PI * t / 3.2f)
            sy = 1f + 0.011f * b
            sx = 1f - 0.0055f * b

            // eyes lead, the body follows 90 ms later and only a fraction of the way
            edx = 1.9f * glanceCurve(t, IDLE_GLANCES)
            val body = glanceCurve((t - 0.09f).coerceAtLeast(0f), IDLE_GLANCES)
            rot = 2.4f * body
            tx = 0.45f * body

            // one lift: weight first, then the settle
            val lf = -lift(t, 5.15f, 1.6f) / 1.6f
            ty = -1.6f * lf
            sy *= 1f + 0.012f * lf
            edy = -0.9f * lf

            eye = blinkAt(t, floatArrayOf(1.35f, 4.55f, 4.95f))
        }

        MochiState.Thinking -> {
            val b = sin(TWO_PI * t / 4.4f)
            sy = 1f + 0.006f * b
            sx = 1f - 0.003f * b
            rot = -1.2f + 0.45f * sin(TWO_PI * t / 4.4f + 1.1f)
            eye = blinkAt(t, floatArrayOf(2.2f, 5.6f))
        }

        MochiState.Happy -> {
            val b = sin(TWO_PI * t / 2.4f)
            sy = 1f + 0.014f * b
            sx = 1f - 0.007f * b
            val s = -lift(t, 0.15f, 2f) / 2f
            ty = -2f * s
            rot = 0.7f * sin(TWO_PI * t / 2.4f + 0.6f)
            edy = -0.5f * s
        }

        MochiState.Surprised -> {
            // frozen first: the held beat is the joke
            if (t >= 0.35f) {
                val k = t - 0.35f
                ty = spring(k, 1.5f, tau = 0.20f, freq = 2.4f)
                sy = 1f - 0.010f * spring(k, 1f, tau = 0.18f, freq = 2.6f)
                sy *= 1f + 0.007f * sin(TWO_PI * k / 3.2f)
            }
        }

        MochiState.Dozing -> {
            val b = sin(TWO_PI * t / 5.2f)
            sy = 1f + 0.020f * b
            sx = 1f - 0.010f * b
            ty = 1.2f + 0.6f * sin(TWO_PI * t / 5.2f - 0.7f)
            rot = 0.5f * sin(TWO_PI * t / 5.2f - 0.7f)
        }

        // The poke faces are held by the poke beat, which supplies the flinch; while they are up the
        // body only breathes, so the beat's own motion is not doubled.
        MochiState.Shy, MochiState.Squint, MochiState.Dizzy, MochiState.Yawn -> {
            val b = sin(TWO_PI * t / 3.2f)
            sy = 1f + 0.011f * b
            sx = 1f - 0.0055f * b
        }
    }

    return MochiPose(tx, ty, rot, sx, sy, edx, edy, eye)
}

/**
 * Loop length per state, in seconds. Each is an exact multiple of that state's breath
 * period and ends after its last event, so pose(loop) equals pose(0) to within 0.001 units
 * and the clock can restart without a visible jump.
 */
fun MochiState.motionLoopSeconds(): Float = when (this) {
    MochiState.Idle -> 6.4f
    MochiState.Thinking -> 4.4f
    MochiState.Happy -> 2.4f
    MochiState.Surprised -> 3.55f
    MochiState.Dozing -> 5.2f
    // The poke faces are held by a beat, not looped by the clock; the length is only here so the
    // mapping stays total. A poke's own duration is what the player uses.
    MochiState.Shy -> 2.6f
    MochiState.Squint -> 2.6f
    MochiState.Dizzy -> 2.6f
    MochiState.Yawn -> 2.6f
}

// ------------------------------------------------------------------ drawing

/**
 * Draws one pose. Same paths as [drawMochi]; the only difference is the transform group.
 *
 * Order of the transform, outermost first:
 *   scale to the viewport
 *   translate(tx, ty)
 *   rotate about (CX, PIVOT_Y)
 *   squash about (CX, BASE_Y)
 */
fun DrawScope.drawMochiAnimated(state: MochiState, pose: MochiPose, showOutline: Boolean = true) {
    val s = size.minDimension / MochiArt.VIEWBOX
    val strokeUnits = if (showOutline) {
        MochiArt.STROKE.coerceAtLeast(MochiArt.MIN_STROKE_DP.dp.toPx() / s)
    } else 0f

    withTransform({
        scale(s, s, Offset.Zero)
        translate(pose.tx, pose.ty)
        rotate(pose.rot, Offset(MochiArt.CX, PIVOT_Y))
        translate(0f, BASE_Y)
        scale(pose.sx * turnSquash(pose.turn), pose.sy, Offset(MochiArt.CX, BASE_Y))
        translate(0f, -BASE_Y)
    }) {
        drawPath(MochiArt.Body, MochiArt.Paper)
        // Seen from behind there is no face, so the shape needs its own edge or it reads as a hole
        // cut out of the page rather than as a solid object. One thin stroke, low alpha, nothing else.
        if (pose.back > 0f) {
            drawPath(
                MochiArt.Body,
                MochiArt.Ink,
                alpha = 0.12f * pose.back.coerceIn(0f, 1f),
                style = Stroke(width = 1.2f),
            )
        }
        if (strokeUnits > 0f) {
            drawPath(
                MochiArt.Body,
                MochiArt.Ink,
                style = Stroke(width = strokeUnits, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        val parts = MochiArt.Face.getValue(state)
        val eyes = parts.dropLast(1)
        val mouth = parts.last()

        // A turned head: the features slide toward the leading edge and squeeze together, and the
        // eye on the far side fades out, so a side view has one eye rather than two squashed ones.
        val faceAlpha = (1f - pose.back.coerceIn(0f, 1f))
        val turnAbs = abs(pose.turn).coerceIn(0f, 1f)
        val faceDX = pose.turn * FACE_SHIFT
        val leadX = MochiArt.CX + pose.turn * LEAD_SHIFT
        val eyeSX = 1f - 0.55f * turnAbs
        val trailingFade = ((turnAbs - 0.45f) / 0.55f).coerceIn(0f, 1f)

        // the eye group: look-around offset, then the lid. Nested inside the body transform.
        withTransform({
            translate(faceDX, 0f)
            scale(eyeSX, 1f, Offset(leadX, MochiArt.EYE_Y))
        }) {
        withTransform({
            translate(pose.eyeDX, pose.eyeDY)
            scale(1f, pose.eyeOpen, Offset(MochiArt.CX, MochiArt.EYE_Y))
        }) {
            eyes.forEachIndexed { index, part ->
                // index 0 is the left eye: it is the one that goes when the body turns right.
                val eyeAlpha = faceAlpha * (if (index == (if (pose.turn > 0f) 0 else 1)) 1f - trailingFade else 1f)
                if (eyeAlpha <= 0.01f) return@forEachIndexed
                if (part.width == 0f) {
                    drawPath(MochiArt.path(part.d), MochiArt.Ink, alpha = eyeAlpha)
                } else {
                    drawPath(
                        MochiArt.path(part.d),
                        MochiArt.Ink,
                        alpha = eyeAlpha,
                        style = Stroke(width = part.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            // the catchlight fades out as the lid closes, otherwise it punches a hole in the line
            val hlAlpha = ((pose.eyeOpen - 0.45f) / 0.45f).coerceIn(0f, 1f)
            val highlights = MochiArt.Highlights.getValue(state)
            if (hlAlpha > 0f && highlights.isNotEmpty()) {
                // Half the eye's offset, the other way: the pupil leads and the highlight lags, which
                // is what makes the eye read as wet rather than printed. Clipped to the eye shapes
                // themselves, so at the clamp extremes the outline trims it instead of the dot
                // crossing the edge of the eye.
                val eyeClip = Path()
                eyes.forEach { part -> eyeClip.addPath(MochiArt.path(part.d)) }
                clipPath(eyeClip) {
                    withTransform({ translate(pose.hlDX, pose.hlDY) }) {
                        highlights.forEach { d ->
                            drawPath(MochiArt.path(d), MochiArt.Paper, alpha = hlAlpha)
                        }
                    }
                }
            }
        }
        }

        if (faceAlpha > 0.01f) {
            withTransform({ translate(faceDX, 0f) }) {
                if (mouth.width == 0f) {
                    drawPath(MochiArt.path(mouth.d), MochiArt.Ink, alpha = faceAlpha)
                } else {
                    drawPath(
                        MochiArt.path(mouth.d),
                        MochiArt.Ink,
                        alpha = faceAlpha,
                        style = Stroke(width = mouth.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}

/** How narrow the body gets at a full side view. A round body seen edge-on is roughly half as wide. */
private fun turnSquash(turn: Float): Float = 1f - 0.34f * abs(turn).coerceIn(0f, 1f)

/** How far the features slide toward the leading edge at a full side view, in viewbox units. */
private const val FACE_SHIFT = 3.4f

/** Where the eye group squeezes toward: the leading edge, not the centre line. */
private const val LEAD_SHIFT = 6f

/**
 * Mochi, animated.
 *
 * [motionEnabled] is the reduced-motion gate: pass false and it draws pose(0) as a still
 * frame, with no infinite transition created at all, so nothing keeps running behind it.
 *
 * Below [MOCHI_MOTION_MIN_SIZE] it is still too, whatever the gate says: at 32 dp the eyes
 * are 5 pixels tall and the blink reads as a flicker on a message row.
 */
@Composable
fun MochiAnimated(
    size: Dp,
    state: MochiState,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true,
    showOutline: Boolean = true,
) {
    if (!motionEnabled || size < MOCHI_MOTION_MIN_SIZE) {
        val still = remember(state) { mochiPose(0f, state) }
        Canvas(modifier.size(size)) {
            drawMochiAnimated(state, still, showOutline)
        }
        return
    }

    // key(state): a state change is a cut, so the clock starts again from 0.
    key(state) {
        val loop = state.motionLoopSeconds()
        val transition = rememberInfiniteTransition(label = "mochi")
        val t by transition.animateFloat(
            initialValue = 0f,
            targetValue = loop,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = (loop * 1000f).roundToInt(), easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "mochiT",
        )
        Canvas(modifier.size(size)) {
            drawMochiAnimated(state, mochiPose(t, state), showOutline)
        }
    }
}
