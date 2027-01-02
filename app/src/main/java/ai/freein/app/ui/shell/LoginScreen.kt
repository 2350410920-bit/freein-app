package ai.freein.app.ui.shell

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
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
            // The mascot waits rather than performs: the slow idle loop is the whole motion.
            MochiAnimated(size = 96.dp, state = MochiState.Idle, modifier = Modifier.testTag("login-mascot"))
            Spacer(Modifier.height(22.dp))
            Text(
                "freein",
                color = c.ink,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = Manrope,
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

            // The consent, above the button, in the words he chose.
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
                    .padding(bottom = 14.dp)
                    .clickable(interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(), indication = null) {
                        // A tap anywhere on the sentence opens the page: the underlined words are the
                        // affordance, and a person who taps the line rather than the words meant the
                        // same thing.
                        uri.openUri(PRIVACY_URL)
                    }
                    .testTag("login-consent"),
            )

            GoogleButton(busy = busy, onClick = onGoogle)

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
        GoogleMark(size = 18.dp)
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

/**
 * The Google mark, drawn rather than imported: four arcs and the bar, in Google's own colours, so
 * the button does not depend on an image asset and stays crisp at any size.
 */
@Composable
fun GoogleMark(size: androidx.compose.ui.unit.Dp = 18.dp) {
    val blue = Color(0xFF4285F4)
    val red = Color(0xFFEA4335)
    val yellow = Color(0xFFFBBC05)
    val green = Color(0xFF34A853)
    Canvas(modifier = Modifier.size(size)) {
        val stroke = this.size.minDimension * 0.22f
        val inset = stroke / 2f
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        val topLeft = Offset(inset, inset)
        // Clockwise from the top: red, blue, green, yellow - the order the mark uses.
        drawArc(color = red, startAngle = 215f, sweepAngle = 70f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
        drawArc(color = blue, startAngle = 285f, sweepAngle = 90f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
        drawArc(color = green, startAngle = 15f, sweepAngle = 90f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
        drawArc(color = yellow, startAngle = 105f, sweepAngle = 110f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
        // The bar that makes the G a G, from the middle out to the right edge.
        drawRect(
            color = blue,
            topLeft = Offset(this.size.width * 0.48f, this.size.height * 0.5f - stroke / 2f),
            size = Size(this.size.width * 0.52f, stroke),
        )
    }
}
