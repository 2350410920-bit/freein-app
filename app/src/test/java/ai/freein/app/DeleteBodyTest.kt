package ai.freein.app

import ai.freein.app.net.DeleteOutcome
import ai.freein.app.net.accountSummary
import ai.freein.app.net.deletedSummary
import ai.freein.app.net.deleteUrl
import ai.freein.app.net.parseDelete
import ai.freein.app.net.signOutNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The delete body the endpoint actually sends, read the way the app reads it.
 *
 * The contract from the endpoint lane: 200 with ok, deleted.messages, deleted.facts,
 * deleted.fact_history, receipt and account. The counts are what the screen shows, because they are
 * the only honest statement of what went, so a parser that quietly defaults them to zero would turn
 * "nothing was deleted" into a success.
 */
class DeleteBodyTest {

    @Test
    fun theRealSuccessBodyIsReadAsCounts() {
        val body = """{"ok":true,"deleted":{"messages":1,"facts":0,"fact_history":0},"receipt":"5055d4dd8946a81dd20147b3de0cd747","account":"none"}"""
        val done = parseDelete(body) as DeleteOutcome.Done
        assertEquals(1, done.messages)
        assertEquals(0, done.facts)
        assertEquals(0, done.factHistory)
        assertEquals("5055d4dd8946a81dd20147b3de0cd747", done.receipt)
        assertEquals("none", done.account)
    }

    @Test
    fun a200WithoutCountsIsNotASuccessTheScreenCanDescribe() {
        assertNull(parseDelete("""{"ok":true}"""))
        assertNull(parseDelete("""{"ok":true,"deleted":null}"""))
        assertNull(parseDelete("""{"ok":false,"deleted":{"messages":0,"facts":0,"fact_history":0}}"""))
        assertNull(parseDelete("not json"))
    }

    @Test
    fun theSummarySaysWhatWentInWordsAndKeepsTheNumbers() {
        val one = DeleteOutcome.Done(messages = 2, facts = 0, factHistory = 0, receipt = "r", account = "none")
        assertEquals("Deleted 2 messages, 0 facts, 0 earlier versions of facts", deletedSummary(one))

        val singular = DeleteOutcome.Done(messages = 1, facts = 1, factHistory = 1, receipt = "r", account = "none")
        assertEquals("Deleted 1 message, 1 fact, 1 earlier version of a fact", deletedSummary(singular))
    }

    @Test
    fun theAccountLineOnlyAppearsWhenTheServerSaidSomethingAboutIt() {
        assertNull(accountSummary("none"))
        assertNull(accountSummary(""))
        assertTrue(accountSummary("removed")!!.contains("removed"))
        assertTrue(accountSummary("kept")!!.contains("kept"))
    }

    @Test
    fun theSignOutLineFollowsWhatHappenedToTheSignInRecord() {
        assertTrue(signOutNote("kept").contains("sign-in record was kept"))
        assertTrue(signOutNote("removed").contains("Nothing of yours is left"))
        assertTrue(signOutNote("none").contains("for this sign-in"))
    }

    @Test
    fun theDeleteEndpointSitsBesideTheClaimOnTheSameOrigin() {
        assertEquals(
            "https://freein-ai.pages.dev/api/app/delete",
            deleteUrl("https://freein-ai.pages.dev/v1"),
        )
        assertEquals(
            "https://freein-ai.pages.dev/api/app/delete",
            deleteUrl("https://freein-ai.pages.dev/v1/"),
        )
        assertEquals(
            "https://freein-ai.pages.dev/api/app/delete",
            deleteUrl("https://freein-ai.pages.dev"),
        )
    }
}
