package ai.freein.app.ui.shell

import ai.freein.app.ui.Allura
import ai.freein.app.ui.Manrope
import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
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
 * The floating control: a filled circle with no border, sitting on the page the way the composer
 * does. This is the app's one chrome object now - home, chat and the invite screen all use it, so a
 * header is a row of these over the content rather than small bordered circles pinned to a bar.
 */
@Composable
fun FloatButton(
    onClick: () -> Unit,
    tag: String,
    size: Dp = D.float,
    content: @Composable () -> Unit,
) {
    // The interaction source is shared with clickable on purpose: pressFeedback reads the same one
    // the tap goes through, so the scale starts on the finger going down and not on release.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill by animateColorAsState(
        targetValue = if (pressed) D.surfacePressed else D.surface,
        animationSpec = tween(durationMillis = 90),
        label = "float-fill",
    )
    Box(
        Modifier
            .size(size)
            .pressFeedback(interaction)
            .clip(CircleShape)
            .background(fill)
            .testTag(tag)
            // No ripple: on a borderless circle the platform's ink reads as a glow, and the fill
            // plus the scale already say the tap landed.
            .clickable(interactionSource = interaction, indication = null) { onClick() },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * Recent chats: two stacked cards, the back one peeking above the front. It replaces the two-rule
 * hamburger, which reads as dated at any size - a bigger hamburger is still a hamburger - and it
 * says what the control opens rather than naming a menu that no longer exists.
 */
@Composable
fun StackGlyph(color: Color, size: Dp = D.floatGlyph, stroke: Dp = 1.6.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = stroke.toPx()
        val r = androidx.compose.ui.geometry.CornerRadius(h * 0.18f, h * 0.18f)
        // the card behind, only its top edge showing
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.2f, h * 0.08f),
            size = androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.5f),
            cornerRadius = r,
            style = Stroke(s),
        )
        // the card in front
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.05f, h * 0.38f),
            size = androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.5f),
            cornerRadius = r,
            style = Stroke(s),
        )
    }
}

/**
 * Mark idea 2: a grid of four rounded squares with the first one filled. The idea is "everything
 * that is here" - a launcher's grid rather than a list, which is what the button opens.
 */
@Composable
fun GridGlyph(color: Color, size: Dp = D.floatGlyph, stroke: Dp = 1.8.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = stroke.toPx()
        val gap = w * 0.14f
        val cell = (w - gap) / 2f
        val r = androidx.compose.ui.geometry.CornerRadius(cell * 0.34f, cell * 0.34f)
        // filled top-left, stroked elsewhere: one weight of ink either way, no second colour
        drawRoundRect(color, Offset(0f, 0f), androidx.compose.ui.geometry.Size(cell, cell), r)
        for (corner in listOf(
            Offset(cell + gap, 0f),
            Offset(0f, cell + gap),
            Offset(cell + gap, cell + gap),
        )) {
            drawRoundRect(
                color = color,
                topLeft = corner,
                size = androidx.compose.ui.geometry.Size(cell, cell),
                cornerRadius = r,
                style = Stroke(s),
            )
        }
    }
}

/**
 * Mark idea 3: a chevron pointing down. The idea is "open what is below" - the sheet this button
 * brings up comes from the bottom edge, and a chevron is that direction without drawing a list.
 */
@Composable
fun DownChevronGlyph(color: Color, size: Dp = D.floatGlyph, stroke: Dp = 2.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = stroke.toPx()
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.18f, h * 0.34f)
            lineTo(w * 0.5f, h * 0.66f)
            lineTo(w * 0.82f, h * 0.34f)
        }
        drawPath(
            path,
            color,
            style = Stroke(s, cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round),
        )
    }
}

/** Which mark the menu button carries. The default is the cards; the others exist so Ash can pick. */
@Composable
fun MenuMark(color: Color, kind: String) {
    when (kind) {
        "grid" -> GridGlyph(color)
        "chevron" -> DownChevronGlyph(color)
        else -> StackGlyph(color)
    }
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
fun ChevronRight(color: Color, size: Dp = 14.dp, stroke: Dp = 1.4.dp, rotate: Float = 0f) {
    Canvas(Modifier.size(size).rotate(rotate)) {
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
