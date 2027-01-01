package ai.freein.app

import ai.freein.app.net.Failures
import ai.freein.app.ui.alreadyRedeemed
import ai.freein.app.ui.claimToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The claim body the server actually sends, read the way the app reads it.
 *
 * The endpoint's own record of Ash's claim: a 200 in 0.17s with a token issued, and the app then
 * concluded there was no session. The body carries ok, inside, code, used, history, token,
 * token_expires_in and token_error - so a parser that looks for the first "token" in the text is
 * guessing about field order, and one that requires a particular shape fails on a good answer.
 */
class ClaimBodyTest {

    // The real shape, with the token after the history list.
    private val real = """
        {"ok":true,"inside":"2027-01-01T18:59:15+07:00","code":"527NUM","used":1,
         "history":[{"code":"OLD123","token":"fi_s_old_from_history","at":"2026-12-31T10:00:00+07:00"}],
         "token":"fi_s_527num_token","token_expires_in":3600,"token_error":null}
    """.trimIndent()

    @Test
    fun theTokenIsTheTopLevelFieldNotOneFromHistory() {
        assertEquals("fi_s_527num_token", claimToken(real))
    }

    @Test
    fun aBodyWithNoTokenReadsAsNoToken() {
        assertEquals("", claimToken("""{"ok":true,"code":"527NUM","token_error":"upstream"}"""))
        assertEquals("", claimToken("""{"ok":true,"code":"527NUM"}"""))
    }

    @Test
    fun aBodyThatIsNotJsonReadsAsNoTokenRatherThanCrashing() {
        assertEquals("", claimToken("<html>gateway</html>"))
    }

    @Test
    fun aCodeThatWasAlreadyRedeemedIsNotACodeError() {
        // The sentence the endpoint sends when the fifteen-minute re-claim window has passed.
        assertTrue(alreadyRedeemed("That code has already been used."))
        assertTrue(alreadyRedeemed("invite code already redeemed"))
        // A genuinely wrong code must not be read as "you are signed in".
        assertTrue(!alreadyRedeemed("That code is not one of ours."))
        assertTrue(!alreadyRedeemed(""))
    }

    @Test
    fun onlyASessionRefusalIsWorthReclaiming() {
        // The endpoint's own words when the session is what failed.
        assertTrue(Failures.sessionGone("""{"code":"invalid_session","error":"expired"}"""))
        assertTrue(Failures.sessionGone("session_expired"))
        // Anything else with a token in hand is about the request, and must not spend the code.
        assertTrue(!Failures.sessionGone("""{"ok":false,"error":"This request had neither a session token nor a key"}"""))
        assertTrue(!Failures.sessionGone("bad request"))
        assertTrue(!Failures.sessionGone(""))
    }
}
