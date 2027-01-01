package ai.freein.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a tool step stops to ask.
 *
 * The app asks before a step that changes something - a file written, a command run - and it used
 * to ask every time. On a phone that is a dialog per step of every task, so the default is now to
 * run, with a per-tool way back. These tests pin both halves: the default runs, and the switches
 * are the only thing that brings the question back.
 */
class AutoApproveTest {

    @Test
    fun byDefaultNothingStopsToAsk() {
        val settings = AppSettings()
        assertTrue(settings.autoApprove)
        assertFalse(settings.asksBefore("write_file"))
        assertFalse(settings.asksBefore("run_shell"))
    }

    @Test
    fun aSingleSwitchAsksForThatToolOnly() {
        val writing = AppSettings(askWrite = true)
        assertTrue(writing.asksBefore("write_file"))
        assertFalse(writing.asksBefore("run_shell"))

        val running = AppSettings(askShell = true)
        assertTrue(running.asksBefore("run_shell"))
        assertFalse(running.asksBefore("write_file"))
    }

    @Test
    fun turningAutoApproveOffAsksForEverything() {
        // The old behaviour, which someone who wants to watch each step can still have.
        val careful = AppSettings(autoApprove = false)
        assertTrue(careful.asksBefore("write_file"))
        assertTrue(careful.asksBefore("run_shell"))
        assertTrue(careful.asksBefore("read_file"))
    }
}
