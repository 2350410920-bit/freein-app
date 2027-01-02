package ai.freein.app.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Allura
import ai.freein.app.ui.Freein
import ai.freein.app.ui.Manrope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.roundToInt

/** The privacy page the consent sentence points at. One place, so the words and the link cannot drift. */
const val PRIVACY_URL = "https://freein-ai.pages.dev/privacy.html"

/**
 * The consent sentence, exactly as Ash wrote it. The three things that must survive any shorter
 * variant are in here: "keeps your prompts and answers", "may use them to train models", and the
 * link to the privacy page. It sits above the button and is not dismissible.
 */
const val CONSENT_SENTENCE =
    "By signing in you agree that freein keeps your prompts and answers and may use them to train models - read the privacy page."

/**
 * The way in: Google, and nothing else. No code field, because the code was the thing standing
 * between a new person and the product.
 *
 * The order on the screen is deliberate: the mascot and what this is, then the consent sentence,
 * then the button. The sentence is above the button rather than below it or in a modal, so nobody
 * can press through it without it having been on screen.
 */
@Composable
fun LoginScreen(
    busy: Boolean,
    error: String?,
    onGoogle: () -> Unit,
    /** Debug only: a mascot scene to play once, for captures. Null in every real build. */
    scene: String? = null,
) {
    val c = Freein.colors
    val uri = LocalUriHandler.current
    val motion = animationsAllowed()
    val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val player = rememberMochiPlayer()
    val scope = rememberCoroutineScope()
    // The character is drawn on its own layer above the page, at the spot the column reserves for
    // it. That is what lets it later walk down onto the button and sit on its edge without moving a
    // single thing in the layout. Both positions are measured in root coordinates, so the delta is
    // exact whatever padding sits between them.
    var mascotAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var rootAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // Where the button's top edge is. The character stands on it, so the layer needs to know.
    var buttonAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .onGloballyPositioned { rootAt = it.positionInRoot() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(72.dp))
            // The mascot is the one thing on this page a person can poke, and it fills the space
            // that copy would otherwise fill. It has a pool of behaviours it picks from at random
            // (MochiPlay owns that, and the one clock that drives it), a tap near its edge makes it
            // lean towards the finger, and the sign-in press gets one happy beat before Google's
            // sheet covers the screen. The box is a fixed size, so nothing it does moves the layout
            // and nothing it does can reach the button.
            val motion = animationsAllowed()
            val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
            val player = rememberMochiPlayer()
            val scope = rememberCoroutineScope()
            // The space the character has always taken, kept exactly as it was: same size, same
            // place. The character itself is drawn on its own layer over the page (below), so it can
            // leave this box without the column moving.
            // The box that has always been here, and the one that takes the taps: it is in the
            // ordinary layout, so a touch reaches it exactly as it always did. The character is
            // drawn on the layer above, at this box's place.
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .onGloballyPositioned { mascotAt = it.positionInRoot() }
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = { at ->
                            // Where the hand lands is where it looks: the offset from the middle of
                            // the mascot, normalised, eased into a gaze. On a phone there is no
                            // hover, so the press is the moment the mascot has a target.
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            player.lookAt((at.x - w / 2f) / (w / 2f), (at.y - h / 2f) / (h / 2f), scope)
                        }) { at ->
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val cx = w / 2f
                            // The target is the body itself, not the box around it: a tap on the
                            // drawn body is a poke, a tap in the empty corner of the box is only
                            // the hand being noticed. That is Ash's rule, and it is why the hit
                            // test walks the body path instead of the rectangle.
                            val onBody = ai.freein.app.ui.shell.mochiHitsBody(at.x, at.y, w, h)
                            // Debug builds only, and only so a capture or a failing test can say
                            // whether a tap arrived at all and whether it counted as the body.
                            ai.freein.app.ui.shell.MochiTrace.say(
                                "tap %.0f,%.0f of %.0fx%.0f body=%s".format(at.x, at.y, w, h, onBody),
                            )
                            // While it is on the floor a tap means "get up", not "do a trick".
                            if (!player.wakeIfDown()) {
                                if (onBody) {
                                    // Only a poke makes a sound, and only if sound is on right now.
                                    val egg = player.poke(fromLeft = at.x < cx, scope)
                                    ai.freein.app.ui.shell.Sounds.play(
                                        ctx,
                                        if (egg) ai.freein.app.ui.shell.Sounds.EASTER
                                        else ai.freein.app.ui.shell.Sounds.POKE,
                                        ai.freein.app.SettingsStore(ctx).load().soundOn,
                                    )
                                } else {
                                    player.tap(near = true, fromLeft = at.x < cx)
                                }
                            }
                        }
                    }
                    .testTag("login-mascot"),
            )

            Spacer(Modifier.height(22.dp))
            // The wordmark wears the site's heading face: Allura, the script the page's h1 uses
            // (site/style.css declares it for the big headings and serves allura-latin.woff2). It is
            // bundled in the app as res/font/allura_regular.ttf, not borrowed from the system, and
            // it is set larger because a script face at 30sp reads smaller than Manrope does.
            Text(
                "freein",
                color = c.ink,
                fontSize = 44.sp,
                fontWeight = FontWeight.Normal,
                fontFamily = Allura,
                modifier = Modifier.testTag("login-wordmark"),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Free, because sponsors pay for it.",
                color = c.ink2,
                fontSize = 14.sp,
                fontFamily = Manrope,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.weight(1f))

            GoogleButton(
                modifier = Modifier.onGloballyPositioned { buttonAt = it.positionInRoot() },
                busy = busy,
                onClick = {
                    if (motion) {
                        // One beat of the mascot first, then Google's sheet. Short enough that the
                        // press still feels immediate, and skipped entirely with animations off.
                        player.signInBeat()
                        scope.launch {
                            delay(340)
                            onGoogle()
                        }
                    } else {
                        onGoogle()
                    }
                },
            )
            // The consent, under the button now, in the words he chose.
            val consent = buildAnnotatedString {
                val linkStart = CONSENT_SENTENCE.indexOf("read the privacy page")
                append(CONSENT_SENTENCE.substring(0, linkStart))
                pushStringAnnotation(tag = "privacy", annotation = PRIVACY_URL)
                withStyle(
                    SpanStyle(
                        color = c.ink,
                        textDecoration = TextDecoration.Underline,
                        fontWeight = FontWeight.Medium,
                    ),
                ) {
                    append("read the privacy page")
                }
                pop()
                append(CONSENT_SENTENCE.substring(linkStart + "read the privacy page".length))
            }
            Text(
                text = consent,
                color = c.ink2,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontFamily = Manrope,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .clickable(interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(), indication = null) {
                        // A tap anywhere on the sentence opens the page: the underlined words are the
                        // affordance, and a person who taps the line rather than the words meant the
                        // same thing.
                        uri.openUri(PRIVACY_URL)
                    }
                    .testTag("login-consent"),
            )

            // Up a little, not glued: the weight above still holds the group below the wordmark, and
            // this space under it lifts the button off the bottom edge.
            Spacer(Modifier.height(44.dp))

            if (error != null) {
                Text(
                    error,
                    color = c.ink2,
                    fontSize = 12.sp,
                    fontFamily = Manrope,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("login-error"),
                )
            }
            Spacer(Modifier.height(28.dp))
        }

        // The character's own layer. It sits above the page, at the spot the column
        // reserved, and it only ever takes a tap that lands on the drawn body - the
        // button underneath keeps every pixel of its own hit area.
            Box(
                modifier = Modifier
                    .offset {
                        val boxPx = 132.dp.toPx()
                        // The body's own base is 92/96 of the way down its box (the art's viewbox),
                        // so standing on the button means putting that line on the button's top
                        // edge - measured from the layout, not nudged until it looked right.
                        val standing = buttonAt.y - rootAt.y - boxPx * (92f / 96f)
                        val rest = mascotAt.y - rootAt.y
                        androidx.compose.ui.unit.IntOffset(
                            (mascotAt.x - rootAt.x).roundToInt(),
                            (rest + (standing - rest) * player.walkToButton.floatValue).roundToInt(),
                        )
                    }
                    .size(132.dp)
                    .testTag("login-mascot-draw"),
                contentAlignment = Alignment.Center,
            ) {
                MochiPlay(
                    size = 132.dp,
                    player = player,
                    motionEnabled = motion,
                    forceScene = scene,
                    signal = when {
                        error != null -> MochiSignal.Failed
                        busy -> MochiSignal.Waiting
                        else -> MochiSignal.Calm
                    },
                )
                // The bubble is placed, not laid out: offset moves it without giving it any space, so
                // the wordmark, the consent line and the button stay exactly where they were. It sits
                // above the mascot, in the gap that is already empty.
                player.bubble?.let { said ->
                    Box(
                        modifier = Modifier
                            .offset(y = (-58).dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.bg2)
                            .border(1.dp, c.line2, RoundedCornerShape(10.dp))
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                            .testTag("login-mascot-bubble"),
                    ) {
                        Text(
                            said,
                            color = c.ink,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

    }
}

/**
 * Continue with Google, on our own dark surface: a pill the width of the column, the mark, and the
 * words. It is the only button on the screen, so it is drawn as the primary action rather than as
 * one option among several.
 */
@Composable
private fun GoogleButton(
    modifier: Modifier = Modifier,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val c = Freein.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(if (busy) c.bg2 else c.ink)
            .clickable(enabled = !busy) { onClick() }
            .padding(horizontal = 20.dp)
            .testTag("login-google"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Google's own "G", from their branding page, not a drawing of it.
        Image(
            painter = painterResource(ai.freein.app.R.drawable.google_g),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(20.dp).testTag("login-google-mark"),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            if (busy) "Signing in..." else "Continue with Google",
            color = if (busy) c.ink2 else c.bg,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = Manrope,
        )
    }
}

