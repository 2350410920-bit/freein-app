package ai.freein.app

import ai.freein.app.ui.MdBlock
import ai.freein.app.ui.inlineMarkdown
import ai.freein.app.ui.markdownBlocks
import ai.freein.app.ui.tableNeedsRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What an answer looks like once it is read rather than printed.
 *
 * Ash saw the source of it: `**bold**` with the asterisks, a table as a wall of pipes, and a code
 * fence that turned into a card before it had finished arriving. These tests pin the three rules
 * that came out of that: marks become formatting, a wide table becomes rows, and nothing is
 * formatted until it is complete.
 */
class MarkdownTest {

    @Test
    fun asterisksBecomeBoldInsteadOfShowing() {
        val styled = inlineMarkdown("This is **important** and this is not")
        assertEquals("This is important and this is not", styled.text)
        assertEquals(1, styled.spanStyles.size)
    }

    @Test
    fun aLinkKeepsItsWordsAndCarriesItsUrl() {
        val styled = inlineMarkdown("see [the docs](https://freein.ai/docs) for more")
        assertEquals("see the docs for more", styled.text)
        assertTrue(styled.getLinkAnnotations(0, styled.length).isNotEmpty())
    }

    @Test
    fun aFenceThatHasClosedIsACodeBlock() {
        val blocks = markdownBlocks("Here:\n```\nnpm i freein\n```\n", streaming = false)
        assertTrue(blocks.any { it is MdBlock.Code && it.code == "npm i freein" })
    }

    @Test
    fun aFenceThatIsStillOpenStaysPlainText() {
        // Mid-stream: the closing fence has not arrived, so there is no card yet. A card that
        // re-copies itself on every token is worse than plain text for a moment.
        val blocks = markdownBlocks("Here:\n```\nnpm i fre", streaming = true)
        assertTrue(blocks.none { it is MdBlock.Code })
        assertTrue(blocks.last() is MdBlock.Plain)
        assertTrue((blocks.last() as MdBlock.Plain).text.contains("npm i fre"))
    }

    @Test
    fun aParagraphThatIsStillGrowingIsNotFormatted() {
        // "**bold" is half a mark. Styling it now means the style flickers as it arrives.
        val growing = markdownBlocks("**bold", streaming = true)
        assertEquals(1, growing.size)
        assertTrue(growing[0] is MdBlock.Plain)

        val finished = markdownBlocks("**bold**\n\n", streaming = true)
        assertTrue(finished[0] is MdBlock.Para)
    }

    @Test
    fun listsAndHeadingsAreBlocksOfTheirOwn() {
        val blocks = markdownBlocks("# Title\n\n- one\n- two\n\n1. first\n2. second\n", streaming = false)
        assertTrue(blocks[0] is MdBlock.Heading && (blocks[0] as MdBlock.Heading).level == 1)
        val bullet = blocks.filterIsInstance<MdBlock.Items>().first()
        assertEquals(listOf("one", "two"), bullet.items)
        assertFalse(bullet.ordered)
        val numbered = blocks.filterIsInstance<MdBlock.Items>().last()
        assertTrue(numbered.ordered)
        assertEquals(2, numbered.items.size)
    }

    @Test
    fun aNarrowTableKeepsItsColumns() {
        val blocks = markdownBlocks("| a | b | c |\n|---|---|---|\n| 1 | 2 | 3 |\n", streaming = false)
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(listOf("a", "b", "c"), table.header)
        assertEquals(listOf(listOf("1", "2", "3")), table.rows)
        assertFalse(tableNeedsRows(table.header, table.rows))
    }

    @Test
    fun aWideTableIsLaidOutAsRows() {
        val header = listOf("model", "input", "output", "context", "latency", "notes")
        val row = listOf("auto", "free", "free", "128k", "0.4s", "picked by the endpoint")
        assertTrue(tableNeedsRows(header, listOf(row)))

        val narrowHeader = listOf("name", "value")
        val longRow = listOf("a very long cell that cannot fit beside another one", "x")
        assertTrue(tableNeedsRows(narrowHeader, listOf(longRow)))
    }
}
