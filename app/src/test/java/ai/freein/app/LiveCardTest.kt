package ai.freein.app

import ai.freein.app.ui.LiveCard
import ai.freein.app.ui.statusLabel
import ai.freein.app.ui.stripLead
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules the phone card follows, the same ones the web card follows. These run on the JVM, so
 * a change that would make the phone tell a different story than the page fails here first.
 */
class LiveCardTest {

    private fun ev(json: String): JsonObject = Json.parseToJsonElement(json) as JsonObject

    @Test
    fun the_last_thing_the_model_said_is_the_answer_and_the_rest_is_narration() {
        val card = LiveCard()
        card.start("lv-1", 1_000)

        card.apply(
            listOf(
                ev("""{"seq":1,"k":"status","s":"running"}"""),
                ev("""{"seq":2,"k":"part","id":"p1","d":"the question","r":"user"}"""),
                ev("""{"seq":3,"k":"text","id":"p2","d":"let me look","r":"assistant"}"""),
                ev("""{"seq":4,"k":"tool","id":"c1","name":"bash","s":"running","arg":"ls"}"""),
                ev("""{"seq":5,"k":"tool","id":"c1","name":"bash","s":"completed","arg":"ls","out":"a.txt"}"""),
                ev("""{"seq":6,"k":"text","id":"p3","d":"done: a.txt","r":"assistant"}"""),
                ev("""{"seq":7,"k":"done","status":"ok"}"""),
            ),
            2_000,
        )

        assertEquals("done: a.txt", card.answer)
        assertEquals("let me look", card.narration)
        assertTrue(card.done)
        assertEquals("done", card.label())
        assertEquals(1, card.tools.size)
        assertEquals("a.txt", card.tools[0].out)
        assertEquals(7, card.since)
    }

    @Test
    fun a_failed_turn_says_failed_and_keeps_the_reason() {
        val card = LiveCard()
        card.start("lv-2", 1_000)
        card.apply(listOf(ev("""{"seq":1,"k":"error","m":"spawn opencode ENOENT"}""")), 2_000)
        assertTrue(card.done)
        assertEquals("failed", card.label())
        assertEquals("spawn opencode ENOENT", card.error)
    }

    @Test
    fun twelve_minutes_of_silence_is_said_out_loud_instead_of_counting_forever() {
        // Twelve, not four: the bot's host restarts for about nine minutes every four hours and a
        // turn queued inside that window is answered when it comes back. Four declared every
        // restart a failure before the runner was even back.
        val card = LiveCard()
        card.start("lv-3", 1_000)
        assertFalse(card.checkSilence(1_000 + LiveCard.SILENT_MS - 1))
        assertTrue(card.checkSilence(1_000 + LiveCard.SILENT_MS))
        assertEquals("no signal from the runner", card.label())
    }

    @Test
    fun a_successful_record_corrects_a_card_that_gave_up_too_early() {
        // The card can be declared silent during a restart; when the runner comes back and the run
        // record says ok, the card must follow it instead of staying failed over a real answer.
        val card = LiveCard()
        card.start("lv-6", 1_000)
        assertTrue(card.checkSilence(1_000 + LiveCard.SILENT_MS))
        assertEquals("no signal from the runner", card.label())
        assertTrue(card.fromRun("ok", 1_000 + LiveCard.SILENT_MS + 60_000, "the answer, late"))
        assertEquals("done", card.label())
        assertEquals("", card.error)
        assertEquals("the answer, late", card.answer)
    }

    @Test
    fun the_run_record_settles_a_turn_the_stream_never_finished() {
        val card = LiveCard()
        card.start("lv-4", 10_000)
        assertTrue(card.fromRun("cancelled", 12_000, ""))
        assertEquals("cancelled", card.label())
        assertTrue(card.done)
    }

    @Test
    fun a_record_older_than_the_grace_does_not_end_a_new_card() {
        // The page and the phone share one rule: a run record settles a card only when it is no
        // more than 60 seconds older than the card, because a run can start just before the card
        // opens. This uses a record 100 seconds older, which is outside that grace, so it must not
        // settle the card. Do not tighten the grace here without changing page.html to match.
        val card = LiveCard()
        card.start("lv-5", 1_000_000)
        assertFalse(card.fromRun("error", 900_000, "old failure"))
        assertFalse(card.done)
    }

    @Test
    fun only_the_leading_sponsored_line_is_stripped() {
        val text = "> Sponsored: an ad\n\nHere is the answer, which quotes > Sponsored: inside it."
        assertEquals("Here is the answer, which quotes > Sponsored: inside it.", stripLead(text))
        assertEquals("no ad here", stripLead("no ad here"))
    }

    @Test
    fun status_labels_match_the_page() {
        assertEquals("done", statusLabel("ok"))
        assertEquals("failed", statusLabel("error"))
        assertEquals("cancelled", statusLabel("cancelled"))
        assertEquals("waiting for you", statusLabel("waiting_approval"))
    }
}
