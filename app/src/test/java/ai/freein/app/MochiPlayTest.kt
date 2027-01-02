package ai.freein.app

import ai.freein.app.ui.shell.MochiBeat
import ai.freein.app.ui.shell.MochiPlayer
import ai.freein.app.ui.shell.MochiTouch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mascot's pool, not its pixels.
 *
 * Ash asked for it to be free-form and plentiful rather than one idle loop with extra beats, so
 * these tests pin the two properties that make it read that way: there is a wide pool, and the
 * chooser never hands back the same behaviour twice in a row, with gaps that do not settle into a
 * rhythm. The drawing itself is proved from the real app with screencaps, not from here.
 */
class MochiPlayTest {

    @Test
    fun thePoolIsWideEnoughToReadAsVaried() {
        assertTrue("idle behaviours: " + MochiBeat.values().size, MochiBeat.values().size >= 8)
        assertTrue("touch behaviours: " + MochiTouch.values().size, MochiTouch.values().size >= 5)
    }

    @Test
    fun theIdlePoolNeverRepeatsTwiceInARow() {
        val player = MochiPlayer()
        var last: MochiBeat? = null
        repeat(500) {
            val beat = player.nextIdle(last)
            assertNotEquals("the same behaviour twice in a row: $beat", last, beat)
            last = beat
        }
    }

    @Test
    fun everyIdleBehaviourIsReachable() {
        // The two blink beats are not in the pool any more: they run on their own three-to-six
        // second clock, so a blink is a rhythm rather than a behaviour. Everything else must still
        // come up.
        val player = MochiPlayer()
        val pool = MochiBeat.values().filter { it != MochiBeat.Blink && it != MochiBeat.BlinkTwice }
        // Quiet for a minute: everything must be reachable, including the four that only come out
        // when nobody has touched it for a while.
        val seen = HashSet<MochiBeat>()
        var last: MochiBeat? = null
        repeat(2000) {
            last = player.nextIdle(last, quietForMs = 60_000L)
            seen.add(last!!)
        }
        assertTrue("reached " + seen.size + " of " + pool.size, seen.size == pool.size)
        assertFalse("a blink came out of the pool", seen.contains(MochiBeat.Blink) || seen.contains(MochiBeat.BlinkTwice))

        // And with a hand on it, none of the four "nobody is here" behaviours may appear.
        val quietOnes = setOf(MochiBeat.Yawn, MochiBeat.Doze, MochiBeat.LookAround, MochiBeat.SitDown)
        var busyLast: MochiBeat? = null
        repeat(2000) {
            busyLast = player.nextIdle(busyLast, quietForMs = 0L)
            assertFalse("$busyLast came out while it was still being touched", busyLast in quietOnes)
        }
    }

    @Test
    fun theGapBetweenBehavioursIsIrregular() {
        val player = MochiPlayer()
        val gaps = (1..80).map { player.nextGapMillis() }
        assertTrue("distinct gaps: " + gaps.distinct().size, gaps.distinct().size > 20)
        assertTrue("shortest gap: " + gaps.min(), gaps.min() >= 900L)
        assertTrue("longest gap: " + gaps.max(), gaps.max() <= 3500L)
    }
}
