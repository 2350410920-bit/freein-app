package ai.freein.app.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * freein mascot, "Mochi". The single drawing implementation: the face is these paths, and
 * MascotFace is a thin wrapper over [Mochi] that keeps the shell's call sites unchanged.
 *
 * Path data is authored in a 96 x 96 box and is the same data the SVGs and the launcher layers
 * are generated from. Nothing here is a gradient, a bitmap or a shadow: a flat body, one ink
 * outline, face shapes in the same ink, and one paper catchlight per solid eye.
 *
 * Legibility rules that matter at 32 dp:
 *  - body is filled first, then stroked with the same path (the stroke straddles the edge, so
 *    the silhouette grows by half a stroke and the shape stays bold at small sizes)
 *  - the on-screen stroke is clamped to 1.05 dp so 32 dp never loses the outline
 *  - expression comes only from eye shape and mouth line; no brows, no blush, no sparkles
 *  - the catchlight is kept at every size: at 32 dp it is the one pixel that stops the eye
 *    reading as a flat dot. It is drawn as its own path so it can be skipped independently.
 */
object MochiArt {
    const val VIEWBOX = 96f

    /** Outline width in viewbox units: 2.9 / 96 = 3.02% of the drawing. */
    const val STROKE = 2.9f

    /** Floor for the on-screen outline. Below this the edge turns to mush. */
    const val MIN_STROKE_DP = 1.05f

    /** Eye centre line, used as the pivot for the blink and the look-around. */
    const val EYE_Y = 52.4f

    /** Centre of the body, horizontally. */
    const val CX = 48f

    /** Paper white. One flat body colour in every state; override per surface if you must. */
    val Paper = Color(0xFFFFFFFF)

    /** Single ink. #101010 rather than #000000: calmer on the #0B0B0B page. */
    val Ink = Color(0xFF101010)

    private val BODY_D =
        "M 47.991,16.597 C 49.878,16.591 51.741,16.724 53.624,16.979 C 55.508,17.234 57.413,17.612 58.698,17.914 C 59.982,18.216 60.645,18.442 61.244,18.647 C 61.842,18.852 62.375,19.036 63.264,19.442 C 64.152,19.849 65.397,20.478 66.611,21.198 C 67.826,21.918 69.010,22.729 70.028,23.512 C 71.045,24.294 71.895,25.049 72.719,25.862 C 73.544,26.676 74.343,27.548 75.206,28.632 C 76.069,29.716 76.994,31.011 77.862,32.391 C 78.730,33.771 79.540,35.236 80.284,36.779 C 81.028,38.322 81.706,39.943 82.376,41.633 C 83.046,43.323 83.708,45.082 84.307,46.812 C 84.906,48.543 85.443,50.245 85.846,51.920 C 86.248,53.594 86.517,55.241 86.605,56.940 C 86.692,58.638 86.598,60.388 86.334,62.070 C 86.070,63.751 85.635,65.364 84.976,66.948 C 84.317,68.533 83.433,70.089 82.331,71.524 C 81.229,72.960 79.908,74.275 78.801,75.186 C 77.695,76.097 76.803,76.604 75.864,77.071 C 74.926,77.537 73.941,77.963 72.609,78.350 C 71.277,78.737 69.600,79.086 67.840,79.379 C 66.081,79.672 64.241,79.909 62.168,80.200 C 60.095,80.491 57.790,80.835 55.439,81.112 C 53.087,81.389 50.688,81.600 48.307,81.607 C 45.925,81.614 43.560,81.417 41.199,81.135 C 38.838,80.853 36.482,80.485 34.375,80.172 C 32.268,79.860 30.412,79.603 28.626,79.303 C 26.840,79.002 25.126,78.658 23.743,78.264 C 22.361,77.871 21.311,77.429 20.364,76.970 C 19.417,76.511 18.573,76.036 17.502,75.177 C 16.430,74.317 15.131,73.072 14.016,71.659 C 12.900,70.246 11.969,68.663 11.280,67.080 C 10.590,65.496 10.141,63.911 9.860,62.236 C 9.578,60.561 9.463,58.795 9.532,57.093 C 9.601,55.391 9.854,53.752 10.246,52.084 C 10.638,50.415 11.170,48.718 11.771,46.996 C 12.371,45.275 13.041,43.529 13.721,41.834 C 14.402,40.139 15.093,38.495 15.839,36.943 C 16.586,35.391 17.388,33.932 18.259,32.540 C 19.131,31.148 20.072,29.823 20.952,28.712 C 21.832,27.601 22.652,26.704 23.480,25.883 C 24.308,25.061 25.144,24.316 26.139,23.545 C 27.135,22.774 28.289,21.977 29.509,21.250 C 30.728,20.524 32.012,19.867 32.959,19.433 C 33.906,18.998 34.514,18.787 35.102,18.585 C 35.690,18.383 36.257,18.191 37.451,17.910 C 38.644,17.629 40.463,17.260 42.328,17.004 C 44.193,16.747 46.105,16.603 47.991,16.597 Z"

    val Body: Path by lazy { path(BODY_D) }

    /** width == 0f means "fill this path", otherwise stroke it at that width. */
    class Part(val d: String, val width: Float)

    private val cache = HashMap<String, Path>()

    fun path(d: String): Path = cache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

    val Face: Map<MochiState, List<Part>> = mapOf(
        MochiState.Idle to listOf(
            Part(
                "M 33.00,43.80 C 36.59,43.80 39.50,47.65 39.50,52.40 C 39.50,57.15 36.59,61.00 33.00,61.00 C 29.41,61.00 26.50,57.15 26.50,52.40 C 26.50,47.65 29.41,43.80 33.00,43.80 Z",
                0f,
            ),
            Part(
                "M 63.00,44.51 C 66.45,44.51 69.24,48.24 69.24,52.85 C 69.24,57.46 66.45,61.19 63.00,61.19 C 59.55,61.19 56.76,57.46 56.76,52.85 C 56.76,48.24 59.55,44.51 63.00,44.51 Z",
                0f,
            ),
            Part(
                "M 43.20,66.40 Q 47.62,70.70 52.80,65.90",
                4.0f,
            ),
        ),
        MochiState.Happy to listOf(
            Part(
                "M 25.52,55.33 Q 33.00,48.80 40.48,55.33",
                4.0f,
            ),
            Part(
                "M 55.52,55.33 Q 63.00,48.80 70.47,55.33",
                4.0f,
            ),
            Part(
                "M 42.05,64.90 Q 48.00,73.07 53.95,64.90",
                4.0f,
            ),
        ),
        MochiState.Surprised to listOf(
            Part(
                "M 24.94,52.40 C 24.94,47.95 28.55,44.34 33.00,44.34 C 37.45,44.34 41.06,47.95 41.06,52.40 C 41.06,56.85 37.45,60.46 33.00,60.46 C 28.55,60.46 24.94,56.85 24.94,52.40 Z",
                0f,
            ),
            Part(
                "M 54.94,52.40 C 54.94,47.95 58.55,44.34 63.00,44.34 C 67.45,44.34 71.06,47.95 71.06,52.40 C 71.06,56.85 67.45,60.46 63.00,60.46 C 58.55,60.46 54.94,56.85 54.94,52.40 Z",
                0f,
            ),
            Part(
                "M 44.50,68.00 C 44.50,66.07 46.07,64.50 48.00,64.50 C 49.93,64.50 51.50,66.07 51.50,68.00 C 51.50,69.93 49.93,71.50 48.00,71.50 C 46.07,71.50 44.50,69.93 44.50,68.00 Z",
                4.0f,
            ),
        ),
        MochiState.Dozing to listOf(
            Part(
                "M 25.20,50.64 Q 33.00,56.60 40.80,50.64",
                4.0f,
            ),
            Part(
                "M 55.20,50.64 Q 63.00,56.60 70.80,50.64",
                4.0f,
            ),
            Part(
                "M 44.74,67.00 L 51.26,67.00",
                4.0f,
            ),
        ),
        // The three faces a poke pulls back, picked at random so a second poke is not the first
        // one again. Monochrome, like every other face: no blush, nothing coloured.
        // A yawn: eyes shut flat, and a mouth open wide enough to be the whole face.
        MochiState.Yawn to listOf(
            Part("M 27.20,52.20 L 38.80,52.20", 4.0f),
            Part("M 57.20,52.20 L 68.80,52.20", 4.0f),
            Part("M 44.30,60.80 Q 48.00,57.60 51.70,60.80 L 51.70,69.40 Q 48.00,72.60 44.30,69.40 Z", 0f),
        ),
        MochiState.Shy to listOf(
            Part("M 26.50,52.60 Q 33.00,59.40 39.50,52.60", 4.0f),
            Part("M 56.50,52.60 Q 63.00,59.40 69.50,52.60", 4.0f),
            Part("M 45.40,66.20 Q 48.00,62.90 50.60,66.20 Q 48.00,70.60 45.40,66.20 Z", 0f),
        ),
        MochiState.Squint to listOf(
            Part("M 26.40,52.20 Q 33.00,47.60 39.60,52.20 Q 33.00,56.80 26.40,52.20 Z", 0f),
            Part("M 56.40,52.20 Q 63.00,47.60 69.60,52.20 Q 63.00,56.80 56.40,52.20 Z", 0f),
            Part("M 44.80,65.60 L 51.20,65.60", 3.0f),
        ),
        MochiState.Dizzy to listOf(
            Part("M 40.40,52.00 L 39.91,54.11 L 38.85,55.95 L 37.33,57.35 L 35.51,58.22 L 33.57,58.51 L 31.68,58.23 L 30.00,57.42 L 28.67,56.18 L 27.79,54.66 L 27.41,52.99 L 27.54,51.33 L 28.13,49.83 L 29.10,48.61 L 30.36,47.77 L 31.75,47.35 L 33.16,47.36 L 34.46,47.77 L 35.53,48.52 L 36.30,49.52 L 36.72,50.65 L 36.78,51.80 L 36.50,52.87 L 35.95,53.77 L 35.19,54.43 L 34.31,54.80 L 33.41,54.89 L 32.57,54.72 L 31.87,54.32 L 31.36,53.76 L 31.07,53.12 L 30.99,52.46 L 31.12,51.87 L 31.40,51.38 L 31.78,51.05 L 32.21,50.88 L 32.63,50.86", 2.2f),
            Part("M 70.40,52.00 L 69.91,54.11 L 68.85,55.95 L 67.33,57.35 L 65.51,58.22 L 63.57,58.51 L 61.68,58.23 L 60.00,57.42 L 58.67,56.18 L 57.79,54.66 L 57.41,52.99 L 57.54,51.33 L 58.13,49.83 L 59.10,48.61 L 60.36,47.77 L 61.75,47.35 L 63.16,47.36 L 64.46,47.77 L 65.53,48.52 L 66.30,49.52 L 66.72,50.65 L 66.78,51.80 L 66.50,52.87 L 65.95,53.77 L 65.19,54.43 L 64.31,54.80 L 63.41,54.89 L 62.57,54.72 L 61.87,54.32 L 61.36,53.76 L 61.07,53.12 L 60.99,52.46 L 61.12,51.87 L 61.40,51.38 L 61.78,51.05 L 62.21,50.88 L 62.63,50.86", 2.2f),
            Part("M 43.60,66.40 L 46.20,63.40 L 48.80,66.40 L 51.40,63.40", 3.0f),
        ),
        MochiState.Thinking to listOf(
            Part(
                "M 31.10,41.49 C 34.62,41.49 37.47,45.03 37.47,49.40 C 37.47,53.77 34.62,57.31 31.10,57.31 C 27.58,57.31 24.73,53.77 24.73,49.40 C 24.73,45.03 27.58,41.49 31.10,41.49 Z",
                0f,
            ),
            Part(
                "M 61.10,41.49 C 64.62,41.49 67.47,45.03 67.47,49.40 C 67.47,53.77 64.62,57.31 61.10,57.31 C 57.58,57.31 54.73,53.77 54.73,49.40 C 54.73,45.03 57.58,41.49 61.10,41.49 Z",
                0f,
            ),
            Part(
                "M 45.41,66.80 L 50.59,66.80",
                4.0f,
            ),
        ),
    )

    /**
     * One paper-coloured catchlight per solid eye, upper-left, drawn after the face.
     * Empty for the states whose eyes are strokes (happy, surprised, dozing): there is no
     * solid eye to put a dot in. Skipping these paths gives flat eyes, nothing else changes.
     */
    val Highlights: Map<MochiState, List<String>> = mapOf(
        MochiState.Idle to listOf(
            "M 29.60,48.79 C 29.60,47.63 30.54,46.69 31.70,46.69 C 32.86,46.69 33.80,47.63 33.80,48.79 C 33.80,49.95 32.86,50.89 31.70,50.89 C 30.54,50.89 29.60,49.95 29.60,48.79 Z",
            "M 59.65,49.35 C 59.65,48.19 60.59,47.25 61.75,47.25 C 62.91,47.25 63.85,48.19 63.85,49.35 C 63.85,50.51 62.91,51.45 61.75,51.45 C 60.59,51.45 59.65,50.51 59.65,49.35 Z",
        ),
        MochiState.Happy to emptyList(),
        MochiState.Surprised to emptyList(),
        MochiState.Dozing to emptyList(),
        // The poke faces draw their eyes as strokes or spirals, so there is no solid eye for a
        // catchlight to sit in.
        MochiState.Shy to emptyList(),
        MochiState.Yawn to emptyList(),
        MochiState.Squint to emptyList(),
        MochiState.Dizzy to emptyList(),
        MochiState.Thinking to listOf(
            "M 27.73,46.08 C 27.73,44.92 28.67,43.98 29.83,43.98 C 30.99,43.98 31.93,44.92 31.93,46.08 C 31.93,47.24 30.99,48.18 29.83,48.18 C 28.67,48.18 27.73,47.24 27.73,46.08 Z",
            "M 57.78,46.63 C 57.78,45.47 58.72,44.53 59.88,44.53 C 61.04,44.53 61.98,45.47 61.98,46.63 C 61.98,47.79 61.04,48.73 59.88,48.73 C 58.72,48.73 57.78,47.79 57.78,46.63 Z",
        ),
    )
}

/** Mochi's own five states. The shell's [Mood] maps onto four of them. */
enum class MochiState { Idle, Happy, Surprised, Dozing, Thinking, Shy, Squint, Dizzy, Yawn }

/** The shell's Mood has no Thinking; map at the call site and leave Mood alone. */
fun Mood.toMochiState(): MochiState = when (this) {
    Mood.Idle -> MochiState.Idle
    Mood.Happy -> MochiState.Happy
    Mood.Surprised -> MochiState.Surprised
    Mood.Dozing -> MochiState.Dozing
}

/**
 * Whether a tap lands on the character's own body, tested against the drawn outline rather than a
 * box around it. The art is scaled from the top-left of its box, so dividing the point by that same
 * scale puts it back in viewbox units, where the body path can answer.
 *
 * This is what keeps the empty corners of the mascot's box from swallowing a tap that was meant for
 * something else, and it is the rule Ash set: the body is the target, not the rectangle it sits in.
 */
fun mochiHitsBody(x: Float, y: Float, w: Float, h: Float): Boolean {
    val s = minOf(w, h) / MochiArt.VIEWBOX
    if (s <= 0f) return false
    val path = androidx.compose.ui.graphics.Path().apply { addPath(MochiArt.Body) }.asAndroidPath()
    val bounds = android.graphics.RectF()
    path.computeBounds(bounds, true)
    val region = android.graphics.Region()
    region.setPath(
        path,
        android.graphics.Region(
            bounds.left.toInt() - 1, bounds.top.toInt() - 1,
            bounds.right.toInt() + 1, bounds.bottom.toInt() + 1,
        ),
    )
    return region.contains((x / s).toInt(), (y / s).toInt())
}

/**
 * Draws Mochi at [size].
 *
 * [showOutline] is false for the launcher foreground only: that tile is already #0B0B0B, so the
 * ink outline would just thicken the edge against the background.
 */
@Composable
fun Mochi(
    size: Dp,
    state: MochiState,
    modifier: Modifier = Modifier,
    disc: Color = MochiArt.Paper,
    ink: Color = MochiArt.Ink,
    showOutline: Boolean = true,
) {
    Canvas(modifier.size(size)) {
        drawMochi(state, disc, ink, showOutline)
    }
}

fun DrawScope.drawMochi(
    state: MochiState,
    disc: Color = MochiArt.Paper,
    ink: Color = MochiArt.Ink,
    showOutline: Boolean = true,
) {
    val s = size.minDimension / MochiArt.VIEWBOX
    val strokeUnits = if (showOutline) {
        MochiArt.STROKE.coerceAtLeast(MochiArt.MIN_STROKE_DP.dp.toPx() / s)
    } else 0f

    withTransform({ scale(s, s, Offset.Zero) }) {
        drawPath(MochiArt.Body, disc)
        if (strokeUnits > 0f) {
            drawPath(
                MochiArt.Body,
                ink,
                style = Stroke(width = strokeUnits, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        MochiArt.Face.getValue(state).forEach { part ->
            if (part.width == 0f) {
                drawPath(MochiArt.path(part.d), ink)
            } else {
                drawPath(
                    MochiArt.path(part.d),
                    ink,
                    style = Stroke(width = part.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
        MochiArt.Highlights.getValue(state).forEach { d ->
            drawPath(MochiArt.path(d), disc)
        }
    }
}
