package ai.freein.app.net

import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * What to tell a person when a call got no answer.
 *
 * The app used to print the exception's own words, so an offline phone showed
 * `Unable to resolve host "freein-ai.pages.dev": No address associated with hostname` in a red
 * bubble. Nobody can act on that. These sentences say what happened, and they never claim a
 * message was saved or sent: on the chat path the request is the only copy.
 *
 * An HTTP refusal is not this: those carry the endpoint's own message (HTTP 4xx/5xx with a JSON
 * body) and are passed through unchanged by the callers.
 */
object Failures {

    /** No usable network, or the host did not resolve. */
    const val OFFLINE = "freein could not be reached. Check the connection and try again."

    /** The connection was made and then went quiet for too long. */
    const val TIMEOUT = "No answer from freein yet."

    /**
     * An HTTP refusal in one sentence, with the next thing to do. A JSON body never reaches the
     * screen: the endpoint's own "error" field is used only when it reads as a sentence, and the
     * status decides the advice.
     */
    fun refusal(code: Int, body: String, invite: String): String {
        val said = Regex("\"error\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1)?.trim().orEmpty()
        return when {
            code == 401 || code == 403 -> when {
                invite.isNotBlank() -> "freein did not accept the invite code this time. Open Settings and enter it again."
                else -> "freein refused this request. Check the key in Settings."
            }
            code == 429 -> "freein is taking too many requests from this phone. Try again in a minute."
            code in 500..599 -> "freein had a problem on its side, so nothing was sent. Try again."
            said.isNotBlank() && !said.startsWith("{") -> said
            else -> "freein refused this request (HTTP $code). Try again."
        }
    }

    fun describe(e: Throwable): String = when (e) {
        is UnknownHostException -> OFFLINE
        is ConnectException -> OFFLINE
        is SocketTimeoutException -> TIMEOUT
        is SSLException -> "The connection to freein was not secure, so nothing was sent. Try again."
        is SocketException -> OFFLINE
        else -> e.message ?: e.toString()
    }
}
