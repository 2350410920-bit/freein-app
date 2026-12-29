package ai.freein.app

import ai.freein.app.agent.Diff
import org.junit.Assert.assertTrue
import org.junit.Test

class DiffTest {

    @Test
    fun newFileShowsEveryLineAsAdded() {
        val diff = Diff.unified("notes.txt", null, "one\ntwo\n")
        assertTrue(diff.contains("--- /dev/null"))
        assertTrue(diff.contains("+one"))
        assertTrue(diff.contains("+two"))
    }

    @Test
    fun changeShowsAddedLineOnly() {
        val old = "Shopping list\n- coffee\n- oat milk\n"
        val new = "Shopping list\n- coffee\n- oat milk\n- bread\n"
        val diff = Diff.unified("notes.txt", old, new)
        assertTrue(diff.contains(" Shopping list"))
        assertTrue(diff.contains("+- bread"))
        assertTrue(!diff.contains("-- coffee"))
    }

    @Test
    fun replacedLineShowsBothSides() {
        val diff = Diff.unified("a.txt", "hello\n", "goodbye\n")
        assertTrue(diff.contains("-hello"))
        assertTrue(diff.contains("+goodbye"))
    }
}
