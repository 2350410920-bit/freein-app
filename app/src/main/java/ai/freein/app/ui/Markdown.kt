package ai.freein.app.ui

import ai.freein.app.ui.shell.D
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The answer's own formatting, rendered instead of printed.
 *
 * The model writes markdown because that is how models write, and Ash was reading the source of it:
 * `**bold**` with the asterisks, a table as a wall of pipes. This file turns that source into
 * blocks and spans. It is deliberately small - the shapes an answer actually uses - and it is
 * forgiving: anything it does not recognise is text, which is what a person would have seen anyway.
 */
internal sealed interface MdBlock {
    /** Text with no formatting applied: what is still arriving, or something not understood. */
    data class Plain(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Para(val text: String) : MdBlock
    data class Items(val ordered: Boolean, val items: List<String>) : MdBlock
    data class Code(val code: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

private class Parsed(val block: MdBlock, val raw: String)

private val FENCE = Regex("^\\s*```(.*)$")
private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val BULLET = Regex("^\\s*[-*+]\\s+(.*)$")
private val NUMBERED = Regex("^\\s*\\d+[.)]\\s+(.*)$")
private val RULE = Regex("^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$")
private val TABLE_SEP = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

/**
 * Splits an answer into blocks.
 *
 * `streaming` is not a hint, it is a rule: a block that is still growing is drawn as plain text,
 * because half of `**bold` styled as it arrives would flicker bold/not-bold on every token. When
 * the text ends with a blank line the last block is finished and is formatted like any other, so a
 * long answer formats as it lands, block by block, and only the growing tail stays plain.
 *
 * A code fence is a code block only once it closes. Until then the lines are plain text: a terminal
 * card that keeps changing its height and re-copying its contents is worse than waiting.
 */
internal fun markdownBlocks(text: String, streaming: Boolean): List<MdBlock> {
    val out = mutableListOf<Parsed>()
    val lines = text.split("\n")
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        val fence = FENCE.find(line)
        if (fence != null) {
            val body = mutableListOf<String>()
            var j = i + 1
            var closed = false
            while (j < lines.size) {
                if (FENCE.matches(lines[j])) {
                    closed = true
                    break
                }
                body += lines[j]
                j++
            }
            if (closed) {
                out += Parsed(MdBlock.Code(body.joinToString("\n")), lines.subList(i, j + 1).joinToString("\n"))
                i = j + 1
            } else {
                // still open: keep it as the plain tail, and let it finish on a later frame
                out += Parsed(MdBlock.Plain(lines.subList(i, lines.size).joinToString("\n")), lines.subList(i, lines.size).joinToString("\n"))
                i = lines.size
            }
            continue
        }

        val heading = HEADING.find(line)
        if (heading != null) {
            out += Parsed(MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim()), line)
            i++
            continue
        }

        if (RULE.matches(line)) {
            out += Parsed(MdBlock.Rule, line)
            i++
            continue
        }

        // A table is a header row, a separator, then rows. Anything less is a paragraph that
        // happens to contain a pipe.
        if (trimmed.contains("|") && i + 1 < lines.size && TABLE_SEP.matches(lines[i + 1]) && lines[i + 1].contains("-")) {
            val header = cells(line)
            val rows = mutableListOf<List<String>>()
            var j = i + 2
            while (j < lines.size && lines[j].trim().startsWith("|")) {
                rows += cells(lines[j])
                j++
            }
            out += Parsed(MdBlock.Table(header, rows), lines.subList(i, j).joinToString("\n"))
            i = j
            continue
        }

        val bullet = BULLET.find(line)
        val numbered = if (bullet == null) NUMBERED.find(line) else null
        if (bullet != null || numbered != null) {
            val ordered = numbered != null
            val items = mutableListOf<String>()
            var j = i
            while (j < lines.size) {
                val b = BULLET.find(lines[j])
                val n = NUMBERED.find(lines[j])
                val item = when {
                    ordered && n != null -> n.groupValues[1]
                    !ordered && b != null -> b.groupValues[1]
                    else -> break
                }
                items += item.trim()
                j++
            }
            out += Parsed(MdBlock.Items(ordered, items), lines.subList(i, j).joinToString("\n"))
            i = j
            continue
        }

        // A paragraph runs to the next blank line or the next thing that is not a paragraph.
        val para = mutableListOf<String>()
        var j = i
        while (j < lines.size) {
            val l = lines[j]
            if (l.trim().isEmpty()) break
            if (FENCE.matches(l) || HEADING.matches(l) || RULE.matches(l)) break
            if (BULLET.matches(l) || NUMBERED.matches(l)) break
            para += l.trim()
            j++
        }
        out += Parsed(MdBlock.Para(para.joinToString("\n")), lines.subList(i, j).joinToString("\n"))
        i = j
    }

    if (streaming && out.isNotEmpty()) {
        val tail = out.last()
        val finished = text.endsWith("\n\n") || text.endsWith("\n")
        val growing = tail.block is MdBlock.Para || tail.block is MdBlock.Items ||
            tail.block is MdBlock.Table || tail.block is MdBlock.Heading
        if (growing && !finished) out[out.size - 1] = Parsed(MdBlock.Plain(tail.raw), tail.raw)
    }
    return out.map { it.block }
}

private fun cells(line: String): List<String> =
    line.trim().trim('|').split("|").map { it.trim() }

/**
 * Inline formatting: bold, italic, inline code, links. Links open in the browser, which is what a
 * link in an answer should do; they are underlined and in the primary ink so they read as links
 * without a colour the design does not have.
 */
internal fun inlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val rest = text.substring(i)
        when {
            rest.startsWith("**") -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(text.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append("**")
                    i += 2
                }
            }
            rest.startsWith("`") -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontFamily = PlexMono, background = D.surfacePressed))
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append("`")
                    i++
                }
            }
            rest.startsWith("[") -> {
                val close = text.indexOf(']', i + 1)
                val open = if (close > 0) text.indexOf('(', close) else -1
                val end = if (open == close + 1) text.indexOf(')', open) else -1
                if (close > 0 && open > 0 && end > open) {
                    val label = text.substring(i + 1, close)
                    val url = text.substring(open + 1, end).trim()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        withLink(LinkAnnotation.Url(url)) {
                            pushStyle(SpanStyle(color = D.ink, textDecoration = TextDecoration.Underline))
                            append(label)
                            pop()
                        }
                    } else {
                        append(label)
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            rest.startsWith("*") && !rest.startsWith("**") -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append("*")
                    i++
                }
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}

/**
 * Draws one block. Colours come in from the caller because an answer sits on the page for a
 * finished turn and inside a surface while it is the assistant's own message box.
 */
@Composable
internal fun MdBlockView(block: MdBlock, color: Color, body: androidx.compose.ui.unit.TextUnit = 15.sp) {
    val lineHeight = (body.value + 6).sp
    when (block) {
        is MdBlock.Plain -> SelectionContainer {
            Text(block.text, color = color, fontSize = body, lineHeight = lineHeight, fontFamily = Manrope)
        }
        is MdBlock.Para -> SelectionContainer {
            Text(inlineMarkdown(block.text), color = color, fontSize = body, lineHeight = lineHeight, fontFamily = Manrope)
        }
        is MdBlock.Heading -> {
            val size = when (block.level) {
                1 -> (body.value + 6).sp
                2 -> (body.value + 3).sp
                else -> (body.value + 1).sp
            }
            SelectionContainer {
                Text(
                    inlineMarkdown(block.text),
                    color = color,
                    fontSize = size,
                    lineHeight = (size.value + 6).sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = Manrope,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        is MdBlock.Items -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEachIndexed { index, item ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (block.ordered) "${index + 1}." else "•",
                        color = color,
                        fontSize = body,
                        lineHeight = lineHeight,
                        fontFamily = if (block.ordered) PlexMono else Manrope,
                        modifier = Modifier.width(if (block.ordered) 22.dp else 16.dp),
                    )
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(inlineMarkdown(item), color = color, fontSize = body, lineHeight = lineHeight, fontFamily = Manrope)
                    }
                }
            }
        }
        is MdBlock.Code -> MdCodeBlock(block.code)
        is MdBlock.Rule -> Box(
            Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(D.divider)
        )
        is MdBlock.Table -> MdTable(block, color, body)
    }
}

/**
 * A command or a block of code: monospace, scrolls sideways rather than wrapping (a wrapped command
 * is a command you cannot read), and copies as one thing.
 */
@Composable
private fun MdCodeBlock(code: String) {
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .background(D.bg, RoundedCornerShape(14.dp))
            .border(1.dp, D.border, RoundedCornerShape(14.dp))
            .testTag("code-block"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 10.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text("code", fontSize = 11.sp, fontFamily = PlexMono, color = D.ink2)
            Spacer(Modifier.weight(1f))
            Text(
                "Copy",
                fontSize = 12.sp,
                color = D.ink2,
                modifier = Modifier
                    .clickable {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        clipboard.setText(AnnotatedString(code))
                    }
                    .testTag("copy"),
            )
        }
        Text(
            text = code,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontFamily = PlexMono,
            color = D.ink,
            softWrap = false,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        )
    }
}

/**
 * A table, if it fits: up to four columns and not too wide for the screen. A wide one becomes one
 * block per row instead - the first cell is the block's heading and the rest are label/value lines -
 * so a table on a phone reads down the page instead of being a scrollbar with numbers in it. Rows
 * stay together: a row is never split across the page break or the block boundary.
 */
/**
 * Whether a table has to be laid out as one block per row instead of columns: more than four
 * columns, or a width that would not fit the screen (each column costs its longest cell).
 */
internal fun tableNeedsRows(header: List<String>, rows: List<List<String>>): Boolean {
    val cols = header.size
    val longest = (0 until cols).maxOfOrNull { c ->
        (listOf(header.getOrNull(c) ?: "") + rows.map { it.getOrNull(c) ?: "" }).maxOfOrNull { it.length } ?: 0
    } ?: 0
    return cols > 4 || cols * 10 + longest * 7 > 300
}

@Composable
private fun MdTable(table: MdBlock.Table, color: Color, body: androidx.compose.ui.unit.TextUnit) {
    val cols = table.header.size
    if (tableNeedsRows(table.header, table.rows)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("table-rows")) {
            table.rows.forEach { row ->
                Column(modifier = Modifier.fillMaxWidth().testTag("table-row")) {
                    Text(
                        inlineMarkdown(row.firstOrNull().orEmpty()),
                        color = color,
                        fontSize = (body.value + 1).sp,
                        lineHeight = (body.value + 6).sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = Manrope,
                    )
                    row.drop(1).forEachIndexed { index, value ->
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 3.dp)) {
                            Text(
                                table.header.getOrNull(index + 1).orEmpty(),
                                color = D.ink2,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                fontFamily = Manrope,
                                modifier = Modifier.width(96.dp),
                            )
                            SelectionContainer(modifier = Modifier.weight(1f)) {
                                Text(inlineMarkdown(value), color = color, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = Manrope)
                            }
                        }
                    }
                }
            }
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .border(1.dp, D.border, RoundedCornerShape(12.dp))
            .testTag("table"),
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            table.header.forEach { cell ->
                Text(
                    inlineMarkdown(cell),
                    color = D.ink2,
                    fontSize = 11.sp,
                    fontFamily = PlexMono,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(D.divider))
        table.rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).testTag("table-row")) {
                (0 until cols).forEach { c ->
                    SelectionContainer(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            inlineMarkdown(row.getOrNull(c).orEmpty()),
                            color = color,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontFamily = Manrope,
                        )
                    }
                }
            }
        }
    }
}
