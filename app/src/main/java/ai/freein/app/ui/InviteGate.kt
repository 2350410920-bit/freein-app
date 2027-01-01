package ai.freein.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The invite code is the door: nothing else in the app opens until the server has accepted a
 * code. It is checked against the same endpoint the web page uses, so the codes are the same
 * codes and there is no list in the app to fall out of date.
 */
@Composable
fun InviteGate(baseUrl: String, onAccepted: (code: String, token: String, name: String) -> Unit) {
    // The design's invite screen; the claim call and its rules are unchanged.
    ai.freein.app.ui.shell.InviteScreen(baseUrl = baseUrl, onAccepted = onAccepted)
}

sealed interface Claim {
    /** The code is good. [name] is what the server calls the account, or empty if it did not say. */
    data class Ok(val token: String = "", val name: String = "") : Claim
    data class Rejected(val message: String) : Claim
    /** No answer, or an answer that is not about the code. The sentence says which. */
    data class Unreachable(
        val message: String = "Could not reach freein. Check your connection and try again.",
    ) : Claim
}

/** The claim endpoint lives beside the API: /v1 is the API prefix, the app pages sit at the root. */
fun claimUrl(baseUrl: String): String {
    val trimmed = baseUrl.trim().trimEnd('/')
    val origin = if (trimmed.endsWith("/v1")) trimmed.dropLast(3) else trimmed
    return origin + "/api/app/claim"
}

// The same client the chat uses, so the session cookie this call sets is the one the next request
// carries. A separate client here would claim a session and then drop it.
private val client = ai.freein.app.net.Session.client

/**
 * One short call. 200 means the code is good, 403 means the server looked and said no, and
 * anything else - no network, a 500, a captive portal - is reported as unreachable rather
 * than as a wrong code, because telling someone their code is bad when the network is down
 * would be a lie.
 */
fun claim(baseUrl: String, code: String): Claim {
    val body = """{"code":${quote(code)}}""".toRequestBody("application/json".toMediaType())
    val request = Request.Builder().url(claimUrl(baseUrl)).post(body).build()
    return try {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            when {
                response.isSuccessful -> Claim.Ok(tokenFrom(text), nameFrom(text))
                response.code == 403 || response.code == 400 -> {
                    val message = Regex("\"error\"\\s*:\\s*\"([^\"]*)\"").find(text)?.groupValues?.get(1)
                    Claim.Rejected(if (message.isNullOrBlank()) "That code is not one of ours." else message)
                }
                // A host that answers, but not with a claim, is not a broken connection: saying
                // "check your connection" for a 404 sends the person to look at the wrong thing.
                response.code == 404 ->
                    Claim.Unreachable("This address does not serve the invite check. Check the endpoint in Settings.")
                response.code == 429 ->
                    Claim.Unreachable("freein is taking too many attempts from this phone. Wait a minute and try again.")
                response.code in 500..599 ->
                    Claim.Unreachable("freein had a problem on its side. Try again in a moment.")
                else -> Claim.Unreachable()
            }
        }
    } catch (e: Exception) {
        // The class, not an instance: `Claim.Unreachable` here is the companion-less data class and
        // does not compile as a value.
        Claim.Unreachable()
    }
}

/** The session token: a string under "token". Without it every later call is refused. */
private fun tokenFrom(body: String): String =
    Regex("\"token\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1)?.trim().orEmpty()

/** The server may name the account; nothing here depends on it saying so. */
private fun nameFrom(body: String): String =
    Regex("\"name\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1)?.trim().orEmpty()

private fun quote(s: String): String = buildString {
    append('"')
    for (ch in s) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            else -> append(ch)
        }
    }
    append('"')
}
