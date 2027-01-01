package ai.freein.app

import ai.freein.app.ui.claimBody
import ai.freein.app.ui.emailFrom
import ai.freein.app.ui.googleMessage
import ai.freein.app.ui.googleReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Google half of the claim, against the endpoint's deployed contract.
 *
 * The field is `id_token`, snake case, beside `code`; the first claim for a person carries both and
 * spends the code there, and after that the token alone is enough. A refused token comes back as a
 * 401 whose body carries code "google" and one of a fixed set of reasons, and those reasons are not
 * interchangeable - an expired sign-in is worth retrying, an unverified email is not.
 */
class GoogleClaimTest {

    @Test
    fun theFirstClaimCarriesTheCodeAndTheToken() {
        assertEquals(
            """{"code":"ABC123","id_token":"eyJhbGci"}""",
            claimBody("ABC123", "eyJhbGci"),
        )
    }

    @Test
    fun afterBindingTheTokenGoesAloneAndNoCodeIsSpent() {
        assertEquals("""{"id_token":"eyJhbGci"}""", claimBody("", "eyJhbGci"))
        assertEquals("""{"id_token":"eyJhbGci"}""", claimBody("   ", "eyJhbGci"))
    }

    @Test
    fun aPlainCodeClaimIsUnchanged() {
        assertEquals("""{"code":"ABC123"}""", claimBody("ABC123", null))
        assertEquals("""{"code":"ABC123"}""", claimBody("ABC123", ""))
    }

    @Test
    fun theGoogleReasonIsOnlyReadFromAGoogleRefusal() {
        val google = """{"ok":false,"code":"google","error":"expired"}"""
        assertEquals("expired", googleReason(google))

        // A refusal about the code is not a Google refusal, even if it has an error field.
        assertNull(googleReason("""{"ok":false,"code":"unknown","error":"That code is not one of ours."}"""))
        assertNull(googleReason("""{"ok":false,"error":"no code here"}"""))
        assertNull(googleReason("not json"))
    }

    @Test
    fun everyReasonGetsItsOwnSentence() {
        val reasons = listOf(
            "not_configured", "malformed", "alg", "unknown_key", "keys_unreachable",
            "bad_signature", "issuer", "audience", "expired", "email_unverified", "no_subject",
        )
        val sentences = reasons.map { googleMessage(it) }
        assertEquals("every reason has a sentence", reasons.size, sentences.count { it.isNotBlank() })

        // The two that must never be confused: one says try again, the other says the account is
        // not usable. A shared "could not verify" for both would be the wrong advice half the time.
        assertNotEquals(googleMessage("expired"), googleMessage("email_unverified"))
        assertTrue(googleMessage("expired").contains("expired"))
        assertTrue(googleMessage("email_unverified").contains("not verified"))
        assertTrue(googleMessage("audience").contains("Update the app"))

        // A reason this build has never heard of still gets a sentence rather than an empty screen.
        assertTrue(googleMessage("something_new").isNotBlank())
    }

    @Test
    fun theBoundAccountIsReadWhenTheServerNamesOne() {
        val body = """{"ok":true,"inside":true,"token":"fi_s_abc","email":"ash@example.com"}"""
        assertEquals("ash@example.com", emailFrom(body))

        // A session with no Google account behind it: no email, and that is not an error.
        assertEquals("", emailFrom("""{"ok":true,"token":"fi_s_abc"}"""))
        assertEquals("", emailFrom("not json"))
    }
}
