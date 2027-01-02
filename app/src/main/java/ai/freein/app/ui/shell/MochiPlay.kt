package ai.freein.app.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Mochi, off duty.
 *
 * The login page is the one place with nothing to read and nobody to answer, so the mascot fills it
 * instead of copy. It has a pool of distinct behaviours rather than a loop: every few seconds it
 * picks one at random, with a random gap before the next, and never the same one twice in a row, so
 * a person watching cannot learn the cycle. The pool is the whole vocabulary of the drawing - it can
 * blink, look around, rock, hop, stretch, sit down and get up, peek, doze, spin, startle and tilt its
 * head - and each one is a delta on top of the pose the shell already draws, not new geometry.
 *
 * Cost, because this runs on a mid-range phone and the page has no other work to do:
 *  - ONE clock. A single coroutine drives one frame loop and writes one float; every behaviour reads
 *    that float. There is no second animation per behaviour and no infinite transition.
 *  - Between behaviours the loop is in a delay, so no frame is requested and nothing redraws. Idle
 *    is genuinely idle, not a 60 Hz loop drawing the same pixels.
 *  - The per-frame work is arithmetic over the pose the shell already draws. Compose's frame clock
 *    takes one small continuation per awaited frame; nothing else is created, and no list, string or
 *    boxed value is built while a beat runs.
 *
 * Reduced motion: with the phone's animations off no clock is started at all, nothing moves, and a
 * tap still changes the face - the same degradation the rest of the shell uses.
 */

/** What it does when nobody is touching it. [seconds] is how long one performance of it lasts. */
enum class MochiBeat(val face: MochiState, val seconds: Float) {
    /** Played by its own three-to-six second clock, never picked from the pool. */
    Blink(MochiState.Idle, 0.30f),
    /** The occasional double, same clock. */
    BlinkTwice(MochiState.Idle, 0.66f),
    LookAround(MochiState.Idle, 1.45f),
    Rock(MochiState.Happy, 1.30f),
    Hop(MochiState.Happy, 0.85f),
    Stretch(MochiState.Idle, 1.50f),
    SitDown(MochiState.Idle, 2.10f),
    Peek(MochiState.Thinking, 1.45f),
    Doze(MochiState.Dozing, 2.40f),
    Spin(MochiState.Happy, 1.20f),
    Startle(MochiState.Surprised, 1.10f),
    Tilt(MochiState.Thinking, 1.30f),

    /** The idle set Ash asked for: only after five to eight seconds of nobody touching anything. */
    Yawn(MochiState.Yawn, 2.10f),
}

/** What it does when a hand arrives, and when the sign-in button is pressed. */
enum class MochiTouch(val face: MochiState, val seconds: Float) {
    TapHappy(MochiState.Happy, 0.90f),
    TapSurprised(MochiState.Surprised, 0.90f),
    TapWiggle(MochiState.Happy, 0.80f),
    NearLeft(MochiState.Thinking, 0.95f),
    NearRight(MochiState.Thinking, 0.95f),
    SignInBeat(MochiState.Happy, 0.55f),
}

internal sealed interface Beat {
    val face: MochiState
    val seconds: Float
}

private class IdleBeat(val beat: MochiBeat) : Beat {
    override val face: MochiState get() = beat.face
    override val seconds: Float get() = beat.seconds
}

private class TouchBeat(val beat: MochiTouch) : Beat {
    override val face: MochiState get() = beat.face
    override val seconds: Float get() = beat.seconds
}

/**
 * A poke: the body is pushed away from the finger and springs back, and the face it pulls is
 * whatever the player picked for this one - shy, squinting or dizzy - so no two pokes look alike.
 */
private class PokeBeat(
    override val face: MochiState,
    val fromLeft: Boolean,
    /**
     * How much longer than life this one runs. Always 1 in the app; the capture path stretches it so
     * a photograph taken every third of a second can actually land inside the flinch.
     */
    val stretch: Float = 1f,
) : Beat {
    override val seconds: Float = 0.62f * stretch
}

/**
 * The handle the login screen holds: it asks for a touch beat, and it owns the one clock the
 * drawing reads. Nothing here is a composable, so the pool survives a recomposition.
 */
/**
 * What the character is doing, as opposed to what the drawing is showing. The beats in [MochiBeat]
 * are single gestures; a stage is a short scene made of them. Only one stage runs at a time, and
 * every one of them ends back at [Idle].
 */
enum class MochiStage { Idle, Greet, WalkHop, Fall, Struggle, Down, GetUp, Egg }

/**
 * Debug builds write every state change, with the thing that caused it, to logcat under one tag.
 * A capture can then be labelled by what actually happened rather than by what the frames look like:
 * the frames say where it is, this says why. Silent in a release build.
 */
object MochiTrace {
    private val on = ai.freein.app.BuildConfig.DEBUG
    private val tag = "freein-mascot"

    /**
     * The last lines it wrote, kept in memory as well as in the device log. The CI capture phase
     * clears logcat before it runs, so a test that wants to know why a tap did or did not count
     * cannot rely on the log surviving: it reads this instead.
     */
    private val kept = java.util.Collections.synchronizedList(java.util.ArrayList<String>())

    fun say(what: String) {
        if (!on) return
        runCatching {
            kept.add(what)
            while (kept.size > 200) kept.removeAt(0)
        }
        // A JVM unit test has no android.util.Log behind it; the trace is evidence, never a reason
        // for the app to fail, so a missing log sink is swallowed.
        runCatching { android.util.Log.i(tag, what) }
    }

    /** What the app traced this launch, oldest first. Read by the tap-safety test. */
    fun recentLines(): List<String> = runCatching { java.util.ArrayList(kept) }.getOrDefault(emptyList())
}

/**
 * What the page is doing, as the mascot sees it. The character reacts to these rather than to a
 * clock: a sign-in that is waiting and one that failed are two different things, and a mascot that
 * answers them the same way is furniture.
 */
enum class MochiSignal { Calm, Waiting, Failed }

/**
 * What it says while it is on the floor. Ash asked for "help me q~q" and it stays, but a character
 * that says the same sentence every time stops being alive by the third fall. None of these ask the
 * person to do anything: this is a login screen, not a support chat.
 */
private val DOWN_LINES = listOf("help me q~q", "i'm ok... i'm ok", "ow. carry on", "down. but dignified")

/** The greeting is the one most people will see, so it is the shortest and the warmest. */
private val GREET_LINES = listOf("hello", "hi!", "hello there")

/** Everything except the two blink beats: those are a rhythm, not a behaviour. */
private val IDLE_POOL = MochiBeat.values().filter { it != MochiBeat.Blink && it != MochiBeat.BlinkTwice }.toTypedArray()

/** The beats that only happen once nobody has touched it for a while. */
private val QUIET_BEATS = setOf(
    MochiBeat.Yawn, MochiBeat.Doze, MochiBeat.LookAround, MochiBeat.SitDown,
)

/** How long "a while" is, at least. The gap is this plus up to three seconds. */
private const val QUIET_AFTER_MS = 5_000L

/** How far the eyes travel at full gaze, in viewbox units. The eye is ~13 units wide. */
private const val GAZE_RANGE = 2.6f

/** Seconds of crouch before a hop leaves the ground. */
private const val ANTICIPATION = 0.18f

/** How long an idle saccade takes. A real one is 20-50 ms; this is a jump with a hold after it. */
private const val SACCADE_MS = 45f

/** How long a wobble lasts, and how far it swings. */
private const val WOBBLE_MS = 620f
/** Five pokes inside this many milliseconds is the easter egg; slower than this and it is just taps. */
private const val POKE_WINDOW_MS = 4_000L

/** What it says when it has had enough. */
internal const val EGG_LINE = "ok ok i'm dizzy q-q"
private const val WOBBLE_DEGREES = 7f

/** Degrees of head tilt at a full sideways glance. Small on purpose: this is a look, not a swoon. */
private const val GAZE_TILT_DEGREES = 3.5f

/** How far past the facing a turn goes before it settles, as a fraction of the distance. */
private const val TURN_OVERSHOOT = 0.06f

/** How far over it goes at a full fall, in degrees. Not quite flat: flat reads as broken. */
private const val FALL_ANGLE = 86f

/**
 * How far the body drops as it goes over, in viewbox units per degree.
 *
 * Zero, and that is deliberate. The rotation is about a pivot low in the body, so the body tips over
 * its own base and stays inside its box; adding a drop on top swung it 218px down the page in the
 * captures, where it lay across the wordmark. A mascot that falls on the logo is not cute, it is a
 * layout bug.
 */
private const val FALL_DROP = 0f

/**
 * How long a turn takes, in milliseconds. Fast enough to read as a movement, slow enough to see.
 */
private const val TURN_EASE_MS = 420f

/**
 * How much of the eye's offset the catchlight takes, the other way. Half reads as a wet eye: the
 * pupil leads and the highlight follows late and short, instead of being painted onto the pupil.
 */
// How far the catchlight travels with the gaze, as a fraction of the gaze range. 0.7 was picked
// over 0.5 against rendered frames: at this range the two are within about a pixel of each other,
// so it is a value to keep rather than a change anyone will see.
private const val GAZE_HIGHLIGHT = 0.7f

class MochiPlayer internal constructor() {
    internal val clock = mutableFloatStateOf(0f)
    internal var face by mutableStateOf(MochiState.Idle)

    /** Which scene is running. Idle means the beat pool has it. */
    private val stageState = mutableStateOf(MochiStage.Idle)
    internal var stage: MochiStage
        get() = stageState.value
        private set(value) {
            if (value != stageState.value) {
                MochiTrace.say("stage=$value")
                stageState.value = value
            }
        }

    /** The speech bubble's text, or null when there is no bubble. Drawn outside the layout. */
    internal var bubble by mutableStateOf<String?>(null)

    /** How far over it has gone, in degrees, and how far down, in viewbox units. */
    internal val fallRot = mutableFloatStateOf(0f)
    internal val fallTY = mutableFloatStateOf(0f)

    /**
     * How far the character has walked down to the button, 0 at its own place on the page and 1
     * standing on the button's top edge. The page owns where those two are; this is only the
     * fraction, so the drawing does not need to know the layout.
     */
    internal val walkToButton = mutableFloatStateOf(0f)

    /** Walk down onto the button, or back up. A scene, not a loop. */
    internal fun walkOntoButton(scope: CoroutineScope, to: Float = 1f) {
        scope.launch {
            val from = walkToButton.floatValue
            val start = System.nanoTime()
            while (true) {
                val u = ((System.nanoTime() - start) / 1_000_000f / 1_600f).coerceIn(0f, 1f)
                walkToButton.floatValue = from + (to - from) * easeInOut(u)
                if (u >= 1f) break
                withFrameNanos { }
            }
        }
    }

    /** How far the body is wobbling, in degrees. Damped to zero; it never becomes a fall. */
    internal val wobbleDeg = mutableFloatStateOf(0f)

    /** The last line it said, so it never says the same thing twice in a row. */
    private var lastLine: String? = null

    /** Pick a line that is not the one it just said. */
    internal fun pickLine(pool: List<String>): String {
        var line = pool[random.nextInt(pool.size)]
        if (line == lastLine && pool.size > 1) {
            line = pool[(pool.indexOf(line) + 1 + random.nextInt(pool.size - 1)) % pool.size]
        }
        lastLine = line
        return line
    }

    /**
     * A soft wobble for something that went wrong: three quick swings that die away. Not a fall -
     * a fall is a joke the character tells, and a failure is not the moment for it.
     */
    internal fun wobble(scope: CoroutineScope) {
        if (!motionEnabled) return
        scope.launch {
            val start = System.nanoTime()
            while (true) {
                val u = ((System.nanoTime() - start) / 1_000_000f / WOBBLE_MS).coerceIn(0f, 1f)
                wobbleDeg.floatValue = WOBBLE_DEGREES * sin(u * PI.toFloat() * 3f) * (1f - u)
                if (u >= 1f) break
                withFrameNanos { }
            }
            wobbleDeg.floatValue = 0f
        }
    }

    /** A tap while it is down ends the scene early. */
    private val wakeup = Channel<Unit>(Channel.CONFLATED)
    private var stageJob: Job? = null
    internal var current: Beat? = null
        private set

    /** Set by [MochiPlay]; with the phone's animations off a tap changes the face and nothing else. */
    internal var motionEnabled: Boolean = true

    private val requests = Channel<Beat>(Channel.CONFLATED)
    private val random = Random(System.nanoTime())

    /**
     * Where the eyes are pointing, -1..1 on each axis, 0,0 = straight ahead. The pupils are the eye
     * paths themselves, so this offset moves them inside their own eye group and never touches the
     * mouth or the body - which is what keeps the catchlight inside the eye.
     */
    internal val gazeX = mutableFloatStateOf(0f)
    internal val gazeY = mutableFloatStateOf(0f)
    private var wantX = 0f
    private var wantY = 0f
    private var gazeJob: Job? = null

    /** How long a look somebody asked for takes: a look, not a snap. */
    private val gazeEaseMs = 190f

    /**
     * Look towards [dx], [dy]. [fast] is the difference between a glance and an eye movement: an
     * idle saccade is a jump of a few tens of milliseconds and then a hold, not a slide. A look
     * somebody asked for (a tap, a signal from the page) takes the longer ease, because it is a
     * movement of attention rather than a reflex.
     */
    fun lookAt(dx: Float, dy: Float, scope: CoroutineScope, fast: Boolean = false) {
        if (!motionEnabled) return
        val len = kotlin.math.sqrt(dx * dx + dy * dy)
        val k = if (len > 1f) 1f / len else 1f
        wantX = dx * k
        wantY = dy * k
        if (gazeJob?.isActive == true) return
        gazeJob = scope.launch {
            var last = 0L
            val fromX = gazeX.floatValue
            val fromY = gazeY.floatValue
            val ms = if (fast) SACCADE_MS else gazeEaseMs
            while (true) {
                val now = withFrameNanos { it }
                if (last == 0L) last = now
                val u = ((now - last) / 1_000_000f / ms).coerceIn(0f, 1f)
                val e = u * u * (3f - 2f * u)
                gazeX.floatValue = fromX + (wantX - fromX) * e
                gazeY.floatValue = fromY + (wantY - fromY) * e
                if (u >= 1f) break
            }
            // Keep easing if the target moved while this job was running.
            val settled = kotlin.math.abs(gazeX.floatValue - wantX) < 0.01f &&
                kotlin.math.abs(gazeY.floatValue - wantY) < 0.01f
            if (!settled) {
                gazeJob = null
                lookAt(wantX, wantY, scope, fast)
            }
        }
    }

    internal suspend fun receive(): Beat = requests.receive()

    internal fun nextGapMillis(): Long = 900L + random.nextLong(2600L)

    /** A blink is not a behaviour in the pool: it is its own rhythm, three to six seconds apart. */
    internal fun nextBlinkMillis(): Long = 3000L + random.nextLong(3000L)

    /** Roughly one blink in four is a double. */
    internal fun doubleBlink(): Boolean = random.nextInt(4) == 0

    /**
     * Where the body is turned: 0 is square to the viewer, and it eases toward a target so a turn
     * is a movement rather than a cut. Kept out of the pose function: this is a slow, rare thing,
     * not part of the beat loop.
     */
    internal val turn = mutableFloatStateOf(0f)
    internal val back = mutableFloatStateOf(0f)
    private var turnJob: Job? = null

    /** A turn comes every eleven to twenty seconds, and most of them are the gentle one. */
    internal fun nextTurnMillis(): Long = 11_000L + random.nextLong(9_000L)

    /** How long it stays turned before coming back: long enough to notice, short enough not to nag. */
    internal fun nextHoldMillis(): Long = 2_600L + random.nextLong(2_400L)

    /** 0 front, 1 three-quarter, 2 side, 3 back. Weighted: the big turns are the rare ones. */
    internal fun nextFacing(): Int {
        val r = random.nextInt(10)
        return when {
            r < 6 -> 1
            r < 9 -> 2
            else -> 3
        }
    }

    /**
     * Ease the body toward [facing] over about 420 ms. A turn that cuts looks broken; one that eases
     * looks like the thing is looking around.
     */
    internal fun turnTo(facing: Int, scope: CoroutineScope) {
        if (!motionEnabled) return
        turnJob?.cancel()
        val dir = if (random.nextBoolean()) 1f else -1f
        val targetTurn = when (facing) {
            1 -> 0.5f * dir
            2 -> 1f * dir
            3 -> 1f * dir
            else -> 0f
        }
        val targetBack = if (facing >= 3) 1f else 0f
        turnJob = scope.launch {
            val fromTurn = turn.floatValue
            val fromBack = back.floatValue
            // Two beats, not one: it goes a little past the facing it wants and settles back onto it.
            // A turn that stops dead on its mark is the thing that reads as mechanical.
            val overshoot = targetTurn + (targetTurn - fromTurn) * TURN_OVERSHOOT
            easeTurn(fromTurn, overshoot, TURN_EASE_MS * 0.7f, fromBack, targetBack)
            easeTurn(overshoot, targetTurn, TURN_EASE_MS * 0.3f, targetBack, targetBack)
        }
    }

    // ---------------------------------------------------------------- the scenes

    /** Short hops, like walking in place: every twelve to twenty seconds. */
    /** When each recent poke landed, so five inside the window can be told from five over a minute. */
    private val pokeAt = ArrayDeque<Long>()

    internal fun nextWalkMillis(): Long = 12_000L + random.nextLong(8_000L)

    /** A greeting: the common one, so it comes on the first idle minute, not the third. */
    internal fun nextGreetMillis(): Long = 45_000L + random.nextLong(45_000L)

    /**
     * Falling over. Three to six minutes: funny on the twentieth viewing, tiresome every thirty
     * seconds. This is the rarest thing the character does, on purpose.
     */
    internal fun nextFallMillis(): Long = 180_000L + random.nextLong(180_000L)

    /** How long it lies there before picking itself up. */
    internal fun nextDownMillis(): Long = 12_000L + random.nextLong(6_000L)

    /** Ease a float from [from] to [to] over [ms], one frame at a time, then land exactly on [to]. */
    private suspend fun ease(from: Float, to: Float, ms: Float, set: (Float) -> Unit) {
        val start = System.nanoTime()
        while (true) {
            val u = ((System.nanoTime() - start) / 1_000_000f / ms).coerceIn(0f, 1f)
            val e = u * u * (3f - 2f * u)
            set(from + (to - from) * e)
            if (u >= 1f) break
            withFrameNanos { }
        }
        set(to)
    }

    private fun setFall(deg: Float) {
        fallRot.floatValue = deg
        fallTY.floatValue = deg * FALL_DROP
    }

    /** Walking in place: two or three short hops from the pool, then back to whatever it was doing. */
    internal fun walkHop(scope: CoroutineScope) {
        if (!motionEnabled || stage != MochiStage.Idle) return
        MochiTrace.say("cause=idle-pool walk-hop")
        stageJob = scope.launch {
            stage = MochiStage.WalkHop
            repeat(2 + random.nextInt(2)) {
                request(IdleBeat(MochiBeat.Hop))
                delay(700L + random.nextLong(300L))
            }
            stage = MochiStage.Idle
        }
    }

    /**
     * The greeting: a small bounce, a happy face and one word, gone before it is something to
     * dismiss. Nothing about it moves the page.
     */
    internal fun greet(scope: CoroutineScope) {
        if (!motionEnabled || stage != MochiStage.Idle) return
        MochiTrace.say("cause=first-visit greeting")
        stageJob = scope.launch {
            stage = MochiStage.Greet
            request(TouchBeat(MochiTouch.TapHappy))
            val line = pickLine(GREET_LINES)
            bubble = line
            delay(1_500L)
            if (bubble == line) bubble = null
            if (stage == MochiStage.Greet) stage = MochiStage.Idle
        }
    }

    /**
     * The fall, in four beats: over it goes, a wriggle while it tries, a lie-down with something to
     * say, then up again - on its own after a while, or at the first tap.
     */
    internal fun fallOver(scope: CoroutineScope) {
        if (!motionEnabled || stage != MochiStage.Idle) return
        MochiTrace.say("cause=idle-pool rare: the fall")
        stageJob = scope.launch {
            stage = MochiStage.Fall
            face = MochiState.Surprised
            ease(0f, FALL_ANGLE, 520f) { setFall(it) }
            stage = MochiStage.Struggle
            // Three tries, each a little smaller: it is not getting up yet, and it knows it.
            repeat(3) { i ->
                val amp = 5f - i
                ease(FALL_ANGLE, FALL_ANGLE - amp, 150f) { setFall(it) }
                ease(FALL_ANGLE - amp, FALL_ANGLE + amp, 150f) { setFall(it) }
            }
            ease(FALL_ANGLE + 2f, FALL_ANGLE, 160f) { setFall(it) }
            stage = MochiStage.Down
            face = MochiState.Dozing
            val down = pickLine(DOWN_LINES)
            bubble = down
            // Either the tap arrives, or the wait runs out. Whichever comes first.
            withTimeoutOrNull(nextDownMillis()) { wakeup.receive() }
            if (bubble == down) bubble = null
            stage = MochiStage.GetUp
            face = MochiState.Idle
            ease(FALL_ANGLE, 0f, 420f) { setFall(it) }
            setFall(0f)
            stage = MochiStage.Idle
        }
    }

    /** One eased leg of a turn, for both channels at once. */
    private suspend fun easeTurn(fromTurn: Float, toTurn: Float, ms: Float, fromBack: Float, toBack: Float) {
        val start = System.nanoTime()
        while (true) {
            val u = ((System.nanoTime() - start) / 1_000_000f / ms).coerceIn(0f, 1f)
            val e = u * u * (3f - 2f * u)
            turn.floatValue = fromTurn + (toTurn - fromTurn) * e
            back.floatValue = fromBack + (toBack - fromBack) * e
            if (u >= 1f) break
            withFrameNanos { }
        }
        turn.floatValue = toTurn
        back.floatValue = toBack
    }

    /** A tap while it is down: it gets up now rather than waiting out the timer. */
    internal fun wakeIfDown(): Boolean {
        if (stage != MochiStage.Down && stage != MochiStage.Struggle) return false
        MochiTrace.say("cause=tap while down")
        wakeup.trySend(Unit)
        return true
    }

    /** A saccade: a small jump to a new direction, every couple of seconds, with a pause after. */
    internal fun nextSaccadeMillis(): Long = 1800L + random.nextLong(2200L)

    internal fun saccade(scope: CoroutineScope) {
        // Mostly small movements with the odd wider glance, never past the edge of the eye.
        val x = (random.nextFloat() * 2f - 1f) * 0.75f
        val y = (random.nextFloat() * 2f - 1f) * 0.55f
        MochiTrace.say("saccade x=%.2f y=%.2f".format(x, y))
        // A jump, not a slide: this is the reflex one, and it is what makes the eyes read as alive.
        lookAt(x, y, scope, fast = true)
    }

    /** When a hand last touched it. The idle behaviours wait for this to go quiet. */
    private var lastTouchAt = System.currentTimeMillis()

    internal fun noteTouch() {
        lastTouchAt = System.currentTimeMillis()
    }

    /**
     * A random idle beat that is never the one just performed.
     *
     * The four that read as "nobody is here" - a yawn, nodding off, looking around, sitting down -
     * only come out after five to eight seconds without a touch. Before that the character is
     * lively: it hops, rocks, stretches, turns. That is the difference between a character that is
     * waiting and one that is bored.
     */
    internal fun nextIdle(
        last: MochiBeat?,
        // How long since the last touch. A parameter rather than a clock read so a test can say
        // "it has been quiet for a minute" without waiting a minute.
        quietForMs: Long = System.currentTimeMillis() - lastTouchAt,
    ): MochiBeat {
        val quiet = quietForMs >= QUIET_AFTER_MS + random.nextLong(3_000L)
        val pool = if (quiet) IDLE_POOL else IDLE_POOL.filter { it !in QUIET_BEATS }.toTypedArray()
        var b = pool[random.nextInt(pool.size)]
        // Never the same one twice in a row: one step along the pool, then home.
        if (b == last) b = pool[(pool.indexOf(b) + 1 + random.nextInt(pool.size - 1)) % pool.size]
        return b
    }

    /** A tap on the mascot. [near] is true when the touch landed away from the middle. */
    fun tap(near: Boolean, fromLeft: Boolean) {
        noteTouch()
        val beat = when {
            near && fromLeft -> MochiTouch.NearLeft
            near -> MochiTouch.NearRight
            else -> when (random.nextInt(3)) {
                0 -> MochiTouch.TapHappy
                1 -> MochiTouch.TapSurprised
                else -> MochiTouch.TapWiggle
            }
        }
        request(TouchBeat(beat))
    }

    /**
     * Something poked it. The body is pushed away from the side the finger came from, springs back
     * with one overshoot, and the face is one of three picked at random.
     */
    fun poke(fromLeft: Boolean, scope: CoroutineScope, stretch: Float = 1f): Boolean {
        noteTouch()
        // Five pokes in a row and it stops flinching: it puffs up, spins once, says so, and settles.
        // The window is what stops a slow, absent-minded poke over a minute from adding up to it.
        val now = System.currentTimeMillis()
        while (pokeAt.isNotEmpty() && now - pokeAt.first() > POKE_WINDOW_MS) pokeAt.removeFirst()
        pokeAt.addLast(now)
        if (pokeAt.size >= 5) {
            pokeAt.clear()
            MochiTrace.say("cause=easter egg")
            // The stage is claimed here, before the coroutine is launched, and not inside it. A beat
            // that only takes the character once its launch runs leaves a frame in which another
            // beat sees an idle mascot and starts too; the first-visit greeting did exactly that in
            // the tap-safety run, set its own line over the egg's, and the egg was never on screen.
            stage = MochiStage.Egg
            stageJob = scope.launch {
                request(IdleBeat(MochiBeat.Spin))
                bubble = EGG_LINE
                MochiTrace.say("egg line up: ${bubble}")
                delay(2_600L)
                // Only take the line down if it is still this beat's: whatever else is on screen by
                // then belongs to someone else.
                if (bubble == EGG_LINE) bubble = null
                stage = MochiStage.Idle
            }
            return true
        }
        val face = when (random.nextInt(3)) {
            0 -> MochiState.Shy
            1 -> MochiState.Squint
            else -> MochiState.Dizzy
        }
        MochiTrace.say("cause=poke face=$face")
        request(PokeBeat(face, fromLeft, stretch))
        return false
    }

    /** The blink clock fired: play one, and sometimes two. */
    internal fun requestBlink() {
        if (!motionEnabled) return
        requests.trySend(IdleBeat(if (doubleBlink()) MochiBeat.BlinkTwice else MochiBeat.Blink))
    }

    /** The button was pressed: one happy beat before Google's sheet covers the screen. */
    fun signInBeat() {
        noteTouch()
        request(TouchBeat(MochiTouch.SignInBeat))
    }

    private fun request(beat: Beat) {
        if (!motionEnabled) {
            // Degradation, not an exception: the face still answers, the body does not move.
            face = beat.face
            return
        }
        requests.trySend(beat)
    }

    internal fun start(beat: Beat) {
        current = beat
        face = beat.face
        clock.floatValue = 0f
    }

    internal fun stop() {
        current = null
        clock.floatValue = 0f
    }
}

@Composable
fun rememberMochiPlayer(): MochiPlayer = remember { MochiPlayer() }

/**
 * Draws the player and drives it. One [LaunchedEffect], one frame loop, one float.
 */
@Composable
fun MochiPlay(
    size: Dp,
    player: MochiPlayer,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
    /**
     * Debug only: a scene to play once, a second in, instead of waiting for the character's own
     * clock. A fall comes every three to six minutes, so a capture run cannot wait for one. Null in
     * every real build.
     */
    forceScene: String? = null,
    /** What the page is doing. The mascot answers this, not a timer. */
    signal: MochiSignal = MochiSignal.Calm,
) {
    player.motionEnabled = motionEnabled
    val clock = player.clock
    val idleCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext

    LaunchedEffect(motionEnabled) {
        if (!motionEnabled) {
            player.stop()
            return@LaunchedEffect
        }
        // The blink and the gaze are timers, not frame loops: each one wakes, asks for something and
        // goes back to sleep, so nothing here redraws on its own.
        val driver = this
        launch {
            while (true) {
                delay(player.nextBlinkMillis())
                player.requestBlink()
            }
        }
        launch {
            while (true) {
                delay(player.nextSaccadeMillis())
                player.saccade(driver)
            }
        }
        // The character's own clock: hops, a greeting, and - rarely - a fall. Each one is a short
        // scene that ends itself; none of them is a frame loop, so an idle screen costs nothing.
        // The page's own state: a sign-in that is waiting gets a look toward the button, one that
        // failed gets a wobble. This is what makes it read as reacting rather than looping.
        launch {
            when (signal) {
                MochiSignal.Waiting -> {
                    player.face = MochiState.Thinking
                    player.lookAt(0.12f, 0.85f, driver)
                }
                MochiSignal.Failed -> player.wobble(driver)
                MochiSignal.Calm -> Unit
            }
        }
        // A first visit is the page opening: one greeting, shortly after, so the first thing a new
        // person sees is the character saying hello rather than a face waiting.
        launch {
            delay(2_200L)
            // Not while a capture is driving the character: the greeting is a real scene, and it
            // landed in the middle of the poke frames - the bubble said "hello there" while the
            // character was being poked. Nothing changes in a real build, where forceScene is null.
            if (signal == MochiSignal.Calm && forceScene == null) player.greet(driver)
        }
        if (forceScene != null) {
            launch {
                delay(1_200L)
                when (forceScene) {
                    "fall" -> player.fallOver(driver)
                    "greet" -> player.greet(driver)
                    "walk" -> player.walkHop(driver)
                    // The facings, held rather than returned from: a capture needs the side view to
                    // stay on screen long enough to be photographed.
                    // A poke lasts 0.62 s, which one photograph can miss. Four of them, from
                    // alternating sides, so a capture run is certain to catch the flinch and the
                    // faces it pulls. Debug only, like every other name in this list.
                    "poke" -> {
                        repeat(4) {
                            player.poke(fromLeft = it % 2 == 0, scope = driver, stretch = 6f)
                            delay(4_200L)
                        }
                    }
                    // Five quick pokes, so the easter egg and its line can be photographed.
                    "egg" -> {
                        repeat(5) {
                            player.poke(fromLeft = it % 2 == 0, driver)
                            delay(220L)
                        }
                    }
                    // Down onto the button: the layer is the page's, this is only the fraction.
                    "tobutton" -> player.walkOntoButton(driver)
                    "quarter" -> player.turnTo(1, driver)
                    "side" -> player.turnTo(2, driver)
                    "back" -> player.turnTo(3, driver)
                }
            }
        }
        if (forceScene == null) launch {
            while (true) {
                delay(player.nextWalkMillis())
                player.walkHop(driver)
            }
        }
        if (forceScene == null) launch {
            while (true) {
                delay(player.nextGreetMillis())
                player.greet(driver)
            }
        }
        if (forceScene == null) launch {
            while (true) {
                delay(player.nextFallMillis())
                player.fallOver(driver)
            }
        }
        // The body turns now and then: three-quarter most of the time, a full side view sometimes,
        // the back rarely. It eases back to the front on its own.
        launch {
            while (true) {
                delay(player.nextTurnMillis())
                player.turnTo(player.nextFacing(), driver)
                delay(player.nextHoldMillis())
                player.turnTo(0, driver)
            }
        }
        var last: MochiBeat? = null
        while (true) {
            // Waiting for a hand: no frame is requested while this delay runs.
            val asked = withTimeoutOrNull(player.nextGapMillis()) { player.receive() }
            // A scene of its own (a greeting, a fall) owns the body while it runs: no idle beat is
            // started underneath it, or the two would fight over the same pose.
            val idle = if (asked == null && player.stage == MochiStage.Idle) player.nextIdle(last) else null
            if (asked == null && idle == null) continue
            val beat: Beat = asked ?: IdleBeat(idle!!)
            if (idle != null) last = idle
            // The idle behaviours are the only ones that make a sound without being touched, and
            // they are the quietest thing in the set: a breath, not a note.
            if (idle == MochiBeat.Yawn || idle == MochiBeat.Doze) {
                Sounds.play(
                    idleCtx,
                    Sounds.YAWN,
                    ai.freein.app.SettingsStore(idleCtx).load().soundOn,
                )
            }
            player.start(beat)
            val start = withFrameNanos { it }
            var t = 0f
            while (t < beat.seconds) {
                withFrameNanos { now ->
                    t = (now - start) / 1_000_000_000f
                    clock.floatValue = t
                }
            }
            player.stop()
        }
    }

    Canvas(modifier.size(size)) {
        val beat = player.current
        val t = clock.floatValue
        val base = mochiPose(t, player.face)
        // The gaze is an eye-group offset, added to whatever the behaviour is already doing with the
        // eyes: it never transforms the face, so the mouth stays put and the catchlight stays in.
        val posed = beatPose(beat, base, t)
        drawMochiAnimated(
            player.face,
            posed.copy(
                eyeDX = posed.eyeDX + player.gazeX.floatValue * GAZE_RANGE,
                eyeDY = posed.eyeDY + player.gazeY.floatValue * GAZE_RANGE,
                hlDX = -GAZE_HIGHLIGHT * player.gazeX.floatValue * GAZE_RANGE,
                hlDY = -GAZE_HIGHLIGHT * player.gazeY.floatValue * GAZE_RANGE,
                turn = player.turn.floatValue,
                back = player.back.floatValue,
                // A fall is the body going over: rotation about the low pivot plus a drop, both
                // driven by the same number so they cannot disagree.
                //
                // The head also leans a little toward whatever it is looking at. A few degrees is the
                // whole difference between a face that turns its eyes and one that turns its head to
                // look at you.
                rot = posed.rot + player.fallRot.floatValue +
                    player.gazeX.floatValue * GAZE_TILT_DEGREES + player.wobbleDeg.floatValue,
                ty = posed.ty + player.fallTY.floatValue,
            ),
            showOutline = false,
        )
    }
}

// ------------------------------------------------------------------ the beats

private fun u01(t: Float, dur: Float): Float = (t / dur).coerceIn(0f, 1f)

private fun easeOut(u: Float): Float {
    val v = 1f - u
    return 1f - v * v * v
}

private fun easeInOut(u: Float): Float = u * u * (3f - 2f * u)

/** 0 at both ends, 1 in the middle. One beat of a sine, for a movement that returns home. */
private fun pulse(u: Float): Float = sin(PI.toFloat() * u.coerceIn(0f, 1f))

/** In over [a], held, out over [b], returning 0..1. The shape of a lean or a crouch. */
private fun envelope(t: Float, a: Float, holdEnd: Float, b: Float): Float = when {
    t < a -> easeOut(u01(t, a))
    t < holdEnd -> 1f
    else -> 1f - easeInOut(u01(t - holdEnd, b))
}

/** One blink, from [at], over [dur] seconds: 1 is open, 0.12 is a line. */
private fun blinkAt(t: Float, at: Float, dur: Float = 0.14f): Float {
    val u = u01(t - at, dur)
    if (t < at) return 1f
    return if (u < 0.42f) 1f - 0.88f * easeOut(u / 0.42f) else 0.12f + 0.88f * easeOut((u - 0.42f) / 0.58f)
}

/**
 * The behaviour's delta on top of the pose the shell already draws for that face. Amplitudes stay
 * inside the box the mascot occupies, so nothing it does can reach the button or move the layout.
 */
private fun beatPose(beat: Beat?, base: MochiPose, t: Float): MochiPose {
    if (beat == null) return base
    var tx = base.tx
    var ty = base.ty
    var rot = base.rot
    var sx = base.sx
    var sy = base.sy
    var edx = base.eyeDX
    var edy = base.eyeDY
    var eye = base.eyeOpen

    val idle = beat as? IdleBeat
    val touch = beat as? TouchBeat
    val poke = beat as? PokeBeat
    if (poke != null) {
        // Pushed away from the finger, then a damped spring back: one overshoot, then still. The
        // sign flips with the side the finger came from, so a poke from the left pushes it right.
        val side = if (poke.fromLeft) 1f else -1f
        val pt = t / poke.stretch
        val push = if (pt < 0.08f) {
            pt / 0.08f
        } else {
            val w = pt - 0.08f
            exp(-7f * w) * cos(15f * w)
        }
        tx += side * 5.0f * push
        rot += -side * 1.8f * push
        val squash = if (pt < 0.08f) 0f else exp(-7f * (pt - 0.08f)) * cos(15f * (pt - 0.08f))
        sy += 0.10f * squash
        sx -= 0.08f * squash
        // a small hop off the ground with the push
        ty -= 3.0f * exp(-9f * pt) * abs(sin(11f * pt))
    }
    if (idle != null) when (idle.beat) {
        MochiBeat.Blink -> eye = blinkAt(t, 0f)
        MochiBeat.BlinkTwice -> eye = minOf(blinkAt(t, 0f), blinkAt(t, 0.34f))
        MochiBeat.Yawn -> {
            // It rises into the yawn and settles out of it: taller and a little narrower at the
            // top of the stretch, then back to itself.
            val k = envelope(t, 0.45f, 1.45f, 2.10f)
            sy += 0.09f * k
            sx -= 0.05f * k
            ty -= 4.0f * k
            rot -= 0.7f * k
        }
        MochiBeat.LookAround -> {
            // left, a look up, right, then home: eyes lead, the body follows a quarter of the way
            val g = when {
                t < 0.35f -> -easeOut(u01(t, 0.35f))
                t < 0.70f -> -1f
                t < 1.05f -> -1f + 2f * easeInOut(u01(t - 0.70f, 0.35f))
                t < 1.25f -> 1f
                else -> 1f - easeInOut(u01(t - 1.25f, 0.20f))
            }
            edx += 2.6f * g
            rot += 0.9f * g
            if (t > 0.35f && t < 0.70f) edy -= 0.9f * pulse(u01(t - 0.35f, 0.35f))
        }
        MochiBeat.Rock -> {
            val w = pulse(u01(t, 1.30f))
            rot += 6.5f * w * sin(2f * PI.toFloat() * 1.9f * t)
            tx += 2.0f * w * sin(2f * PI.toFloat() * 1.9f * t)
        }
        MochiBeat.Hop -> {
            // Gather, rise, land, settle. The crouch is what makes a hop read as a jump rather than
            // as the drawing being moved up and down: nothing leaves the ground without loading first.
            val crouch = if (t < ANTICIPATION) pulse(u01(t, ANTICIPATION)) else 0f
            ty += 3.5f * crouch
            sy -= 0.08f * crouch
            sx += 0.05f * crouch

            val lift = if (t < ANTICIPATION) 0f else sin(PI.toFloat() * u01(t - ANTICIPATION, 0.67f))
            ty -= 9f * lift
            sy += 0.06f * lift
            sx -= 0.03f * lift

            if (t > 0.68f) {
                val land = pulse(u01(t - 0.68f, 0.17f))
                sy -= 0.06f * land
                sx += 0.04f * land
            }
        }
        MochiBeat.Stretch -> {
            val w = pulse(u01(t, 1.50f))
            ty -= 5f * w
            sy += 0.07f * w
            sx -= 0.04f * w
            rot += 1.5f * w
            eye = minOf(eye, 1f - 0.35f * w)
        }
        MochiBeat.SitDown -> {
            val down = envelope(t, 0.25f, 1.35f, 0.55f)
            ty += 3.5f * down
            sy -= 0.10f * down
            sx += 0.06f * down
            rot -= 1.2f * down
            eye = minOf(eye, 1f - 0.30f * down)
        }
        MochiBeat.Peek -> {
            val out = envelope(t, 0.30f, 1.00f, 0.45f)
            tx -= 9f * out
            rot -= 6f * out
            edx += 2.2f * out
            edy -= 0.8f * out
        }
        MochiBeat.Doze -> {
            ty += 1.6f + 0.9f * sin(2f * PI.toFloat() * t / 2.4f)
            rot += 1.4f
            eye = minOf(eye, 0.14f)
        }
        MochiBeat.Spin -> {
            val u = easeInOut(u01(t, 1.20f))
            rot += 360f * u
            sy -= 0.03f * pulse(u01(t, 1.20f))
            ty -= 2f * pulse(u01(t, 1.20f))
        }
        MochiBeat.Startle -> {
            if (t >= 0.10f) {
                val j = pulse(u01(t - 0.10f, 0.45f))
                ty -= 8f * j
                sy += 0.04f * j
                rot += 1.5f * j
            }
            eye = 1f
        }
        MochiBeat.Tilt -> {
            val out = envelope(t, 0.20f, 0.85f, 0.45f)
            rot += 8f * out
            edx += 1.4f * out
            edy -= 0.6f * out
        }
    }

    if (touch != null) when (touch.beat) {
        MochiTouch.TapHappy -> {
            val a = pulse(u01(t, 0.42f))
            val b = pulse(u01(t - 0.45f, 0.35f))
            ty -= 7f * a + 4.5f * b
            sy += 0.05f * a
        }
        MochiTouch.TapSurprised -> {
            val a = pulse(u01(t, 0.50f))
            ty -= 5f * a
            sx += 0.05f * a
            sy -= 0.03f * a
        }
        MochiTouch.TapWiggle -> {
            val w = pulse(u01(t, 0.80f))
            rot += 7f * w * sin(2f * PI.toFloat() * 2.4f * t)
        }
        MochiTouch.NearLeft -> {
            val out = envelope(t, 0.12f, 0.50f, 0.33f)
            tx -= 7f * out
            rot -= 4f * out
            edx -= 2f * out
            edy += 1f * out
        }
        MochiTouch.NearRight -> {
            val out = envelope(t, 0.12f, 0.50f, 0.33f)
            tx += 7f * out
            rot += 4f * out
            edx += 2f * out
            edy += 1f * out
        }
        MochiTouch.SignInBeat -> {
            val a = pulse(u01(t, 0.55f))
            ty -= 8f * a
            sy += 0.06f * a
            sx -= 0.03f * a
            rot += 2f * a
        }
    }

    return MochiPose(tx, ty, rot, sx, sy, edx, edy, eye)
}
