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
import kotlinx.serialization.json.contentOrNull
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
                response.isSuccessful -> {
                    val token = claimToken(text)
                    if (ai.freein.app.BuildConfig.DEBUG) {
                        // A 200 that carries a token and a 200 that does not look identical from the
                        // outside, and the difference is the whole bug: say which one arrived.
                        android.util.Log.d(
                            "freein-claim",
                            "200 token=" + (if (token.isBlank()) "NONE" else "yes") +
                                " body=" + text.take(300),
                        )
                    }
                    if (token.isBlank()) {
                        // A 200 without a session is not a good code with a hiccup: nothing later can
                        // work. Saying so is better than falling through to "did not accept the code".
                        Claim.Unreachable("freein answered but sent no session. Try the code again.")
                    } else {
                        Claim.Ok(token, nameFrom(text))
                    }
                }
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

/**
 * The session token: the string under the top-level key "token".
 *
 * Read as JSON, not with a regex over the text. The claim's body carries ok, inside, code, used,
 * history, token, token_expires_in and token_error, and a regex that looks for the first "token"
 * in the text is a guess about field order and nesting - `history` is a list that can hold earlier
 * claims. Only the top-level key is the token this claim minted.
 */
internal fun claimToken(body: String): String = try {
    val obj = kotlinx.serialization.json.Json.parseToJsonElement(body)
        .let { it as? kotlinx.serialization.json.JsonObject }
    obj?.get("token")?.let { element ->
        (element as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    }.orEmpty()
} catch (e: Exception) {
    ""
}

/**
 * "This code has already been used" is not a code error, it is a statement about the account: the
 * code was redeemed, and the phone is holding (or was holding) the session it bought. Treating it as
 * a bad code is how a person who is signed in gets told their code is wrong.
 */
internal fun alreadyRedeemed(message: String): Boolean {
    val m = message.lowercase()
    val used = m.contains("already") && (m.contains("used") || m.contains("redeem") || m.contains("claimed"))
    return used || m.contains("already been used") || m.contains("already used")
}

/** The server may name the account; nothing here depends on it saying so. */
private fun nameFrom(body: String): String = try {
    val obj = kotlinx.serialization.json.Json.parseToJsonElement(body)
        .let { it as? kotlinx.serialization.json.JsonObject }
    obj?.get("name")?.let { element ->
        (element as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    }.orEmpty()
} catch (e: Exception) {
    ""
}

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
