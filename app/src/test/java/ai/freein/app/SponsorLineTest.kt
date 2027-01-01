package ai.freein.app

import ai.freein.app.ui.sponsorLineAllowed
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the sponsor line is allowed to appear.
 *
 * It used to be drawn under every assistant bubble, so a turn that said "let me look" before
 * answering carried two of them, and main saw exactly that in a frame: two ads in a conversation
 * three messages long. The rule now is a floor - a one-question conversation gets none - and the
 * line itself hangs off the last answer of a turn only.
 */
class SponsorLineTest {

    @Test
    fun aShortConversationGetsNoSponsorLine() {
        assertFalse("an empty conversation must not carry an ad", sponsorLineAllowed(0))
        assertFalse("one question must not carry an ad", sponsorLineAllowed(1))
    }

    @Test
    fun fromTheSecondQuestionOnItIsAllowed() {
        assertTrue(sponsorLineAllowed(2))
        assertTrue(sponsorLineAllowed(9))
    }
}
