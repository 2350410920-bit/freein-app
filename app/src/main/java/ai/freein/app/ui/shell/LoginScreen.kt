package ai.freein.app.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.sp
import ai.freein.app.ui.Freein
import ai.freein.app.ui.Manrope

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
) {
    val c = Freein.colors
    val uri = LocalUriHandler.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(72.dp))
            // The mascot is the one thing on this page a person can poke. A tap gives one of three
            // answers in turn - a smile, a wiggle, a surprised face - and when the page sits idle it
            // hops down towards the button and back by itself, so a person waiting sees something
            // alive rather than a still image. With the phone's animations switched off nothing
            // moves: the tap still changes the face, which is the simple state change it degrades to.
            var taps by remember { mutableStateOf(0) }
            var mood by remember { mutableStateOf(MochiState.Idle) }
            var hopTarget by remember { mutableStateOf(0f) }
            val motion = animationsAllowed()
            val scope = rememberCoroutineScope()
            val hop by animateFloatAsState(
                targetValue = if (motion) hopTarget else 0f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                label = "mascot-hop",
            )
            val squash by animateFloatAsState(
                targetValue = if (motion && mood == MochiState.Happy) 1.06f else 1f,
                animationSpec = tween(durationMillis = 220),
                label = "mascot-squash",
            )
            // A tap is a reaction, not a toggle: the face answers for a moment and then goes back to
            // waiting. Cycling the three means the fourth tap does not repeat the first answer.
            LaunchedEffect(taps) {
                if (taps == 0) return@LaunchedEffect
                mood = when (taps % 3) {
                    1 -> MochiState.Happy
                    2 -> MochiState.Surprised
                    else -> MochiState.Happy
                }
                delay(1400)
                mood = MochiState.Idle
            }
            // Idle behaviour: nine quiet seconds, then one hop towards the button and back.
            LaunchedEffect(taps, motion) {
                if (!motion) return@LaunchedEffect
                while (true) {
                    delay(9000)
                    hopTarget = 18f
                    delay(560)
                    hopTarget = 0f
                }
            }
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .offset(y = hop.dp)
                    .scale(squash)
                    .clickable(interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(), indication = null) {
                        taps += 1
                    }
                    .testTag("login-mascot"),
            ) {
                MochiAnimated(size = 128.dp, state = mood)
            }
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

            GoogleButton(busy = busy, onClick = onGoogle)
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
    }
}

/**
 * Continue with Google, on our own dark surface: a pill the width of the column, the mark, and the
 * words. It is the only button on the screen, so it is drawn as the primary action rather than as
 * one option among several.
 */
@Composable
private fun GoogleButton(busy: Boolean, onClick: () -> Unit) {
    val c = Freein.colors
    Row(
        modifier = Modifier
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

