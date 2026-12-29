package ai.freein.app

import ai.freein.app.agent.Workspace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class WorkspaceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun workspace() = Workspace(tmp.newFolder("ws"))

    @Test
    fun writeAndReadRoundTrip() {
        val ws = workspace()
        ws.write("notes.txt", "hello")
        assertEquals("hello", ws.read("notes.txt"))
        assertTrue(ws.exists("notes.txt"))
    }

    @Test
    fun writesIntoSubfolders() {
        val ws = workspace()
        ws.write("src/app/main.kt", "fun main() {}")
        assertTrue(ws.exists("src/app/main.kt"))
        assertTrue(ws.list(".").any { it.startsWith("src/") })
    }

    @Test(expected = IOException::class)
    fun refusesParentTraversal() {
        workspace().read("../../etc/passwd")
    }

    @Test(expected = IOException::class)
    fun refusesAbsolutePathOutsideRoot() {
        workspace().write("/data/local/tmp/evil.sh", "rm -rf")
    }

    @Test
    fun listsSeededFiles() {
        val ws = workspace()
        ws.seed()
        val entries = ws.list(".")
        assertTrue(entries.any { it.startsWith("notes.txt (") })
        assertTrue(entries.any { it.startsWith("README.md (") })
    }
}
