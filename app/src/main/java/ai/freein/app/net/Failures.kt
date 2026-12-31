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

    fun describe(e: Throwable): String = when (e) {
        is UnknownHostException -> OFFLINE
        is ConnectException -> OFFLINE
        is SocketTimeoutException -> TIMEOUT
        is SSLException -> "The connection to freein was not secure, so nothing was sent. Try again."
        is SocketException -> OFFLINE
        else -> e.message ?: e.toString()
    }
}
