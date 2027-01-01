package ai.freein.app.ui.shell

import ai.freein.app.ui.Allura
import ai.freein.app.ui.Manrope
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text

/**
 * The frame draws every header control the same way: a 32px circle with a 1px stroke and a thin
 * glyph inside. These are drawn rather than typed, because a font's "‹" and "+" are the wrong
 * weight and sit on a different baseline from the frame's.
 */
@Composable
fun IconCircle(
    onClick: () -> Unit,
    tag: String,
    size: Dp = 32.dp,
    stroke: Dp = 1.dp,
    borderColor: Color = D.border,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .border(stroke, borderColor, CircleShape)
            .testTag(tag)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A chevron pointing left, drawn as two lines like the frame's back button. */
@Composable
fun ChevronLeft(color: Color, size: Dp = 16.dp, stroke: Dp = 1.5.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = stroke.toPx()
        drawLine(color, Offset(w * 0.62f, h * 0.22f), Offset(w * 0.34f, h * 0.5f), s, StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.5f), Offset(w * 0.62f, h * 0.78f), s, StrokeCap.Round)
    }
}

/** A chevron pointing right, for a row that opens something. */
@Composable
fun ChevronRight(color: Color, size: Dp = 14.dp, stroke: Dp = 1.4.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = stroke.toPx()
        drawLine(color, Offset(w * 0.38f, h * 0.22f), Offset(w * 0.64f, h * 0.5f), s, StrokeCap.Round)
        drawLine(color, Offset(w * 0.64f, h * 0.5f), Offset(w * 0.38f, h * 0.78f), s, StrokeCap.Round)
    }
}

/** The plus in the chat header. */
@Composable
fun PlusGlyph(color: Color, size: Dp = 14.dp, stroke: Dp = 1.5.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = stroke.toPx()
        drawLine(color, Offset(w * 0.5f, h * 0.16f), Offset(w * 0.5f, h * 0.84f), s, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.5f), Offset(w * 0.84f, h * 0.5f), s, StrokeCap.Round)
    }
}

/** The menu in the Home header: two rules, as the frame draws them. */
@Composable
fun MenuGlyph(color: Color, size: Dp = 16.dp, stroke: Dp = 1.5.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = stroke.toPx()
        drawLine(color, Offset(0f, h * 0.36f), Offset(w, h * 0.36f), s, StrokeCap.Round)
        drawLine(color, Offset(0f, h * 0.66f), Offset(w, h * 0.66f), s, StrokeCap.Round)
    }
}

/** The send arrow: an up arrow with a head, not a font's "↑". */
@Composable
fun ArrowUp(color: Color, size: Dp = 16.dp, stroke: Dp = 1.8.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = stroke.toPx()
        drawLine(color, Offset(w * 0.5f, h * 0.82f), Offset(w * 0.5f, h * 0.2f), s, StrokeCap.Round)
        drawLine(color, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.24f, h * 0.46f), s, StrokeCap.Round)
        drawLine(color, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.76f, h * 0.46f), s, StrokeCap.Round)
    }
}

/**
 * The wordmark: "free" upright, "in" in an italic serif, as the frame sets it. Both halves are one
 * text run with two spans, so they share a baseline instead of being centred against each other.
 * The faces are bundled wordmark subsets (see Theme.kt and NOTICE-wordmark.txt); the italic half is
 * a true italic file, so no synthetic slant is applied on top of it.
 */
@Composable
fun Wordmark(color: Color = D.ink) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = D.tWordmark)) {
                append("free")
            }
            // Allura is a script: the design sets the "in" about 1.6 times the size of "free" so the
            // two halves read as one word rather than a word with a tail.
            withStyle(
                SpanStyle(
                    fontFamily = Allura,
                    fontWeight = FontWeight.Normal,
                    fontSize = (D.tWordmark.value * 1.6f).sp,
                )
            ) {
                append("in")
            }
        },
        color = color,
    )
}
