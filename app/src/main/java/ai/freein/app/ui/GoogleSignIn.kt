package ai.freein.app.ui

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/**
 * Google sign-in, as the platform does it now: Credential Manager shows the picker, and the
 * googleid artifact hands back an ID token for the account the person chose.
 *
 * This is how the account behind a session is identified. It is not a way in: the invite code is
 * still what admits someone, and a person who never signs in keeps working exactly as they do
 * today on their device session.
 */
sealed interface GoogleOutcome {
    /** The token to send to the claim, so the server can bind the code to that account. */
    data class Token(val idToken: String) : GoogleOutcome

    /** The person closed the picker. Nothing happened, and nothing should be said about it. */
    data object Cancelled : GoogleOutcome

    /** No Play Services, or no account on the phone: nothing to pick from. */
    data class Unavailable(val message: String) : GoogleOutcome

    /** Something else went wrong, with the platform's own words when it gave any. */
    data class Failed(val message: String) : GoogleOutcome
}

/**
 * Asks the platform for an ID token for [serverClientId].
 *
 * The context has to be an Activity: the picker is a UI, and the platform refuses a non-Activity
 * context rather than showing nothing. The caller passes one; this function never starts an
 * Activity of its own.
 */
suspend fun googleIdToken(
    context: Context,
    serverClientId: String,
): GoogleOutcome {
    if (serverClientId.isBlank()) {
        // A build without the audience configured cannot get a token anyone would accept. Saying so
        // is better than a picker that appears and then fails at the server.
        return GoogleOutcome.Unavailable("Google sign-in is not configured in this build.")
    }
    return try {
        val manager = CredentialManager.create(context)
        val option = GetGoogleIdOption.Builder()
            // Not filtered to accounts that already used this app: someone signing in for the first
            // time has no such history, and an empty picker would read as "no account".
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(serverClientId)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        val response = manager.getCredential(context, request)
        val credential = response.credential
        when {
            credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL -> {
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                GoogleOutcome.Token(google.idToken)
            }
            else -> GoogleOutcome.Failed("The phone returned a credential this app cannot use.")
        }
    } catch (e: GetCredentialCancellationException) {
        GoogleOutcome.Cancelled
    } catch (e: NoCredentialException) {
        GoogleOutcome.Unavailable("No Google account on this phone. Add one in Android settings, or keep using the app without signing in.")
    } catch (e: GoogleIdTokenParsingException) {
        GoogleOutcome.Failed("Google sent a token this app could not read.")
    } catch (e: GetCredentialException) {
        GoogleOutcome.Failed(platformMessage(e))
    } catch (e: Exception) {
        // Play Services missing shows up as a plain Exception from the manager's creation on some
        // phones, and that is a "this device cannot do this", not a crash.
        GoogleOutcome.Unavailable("Google sign-in is not available on this phone. The app works without it.")
    }
}

/**
 * What to show for a failure. The platform's message is used when it has one, because it knows
 * more than the app does about why the picker did not open.
 */
internal fun platformMessage(e: GetCredentialException): String {
    val type = e.type?.takeIf { it.isNotBlank() }
    val message = e.message?.takeIf { it.isNotBlank() }
    return when {
        message != null -> "Google sign-in failed: $message"
        type != null -> "Google sign-in failed ($type)."
        else -> "Google sign-in failed."
    }
}
