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
fun InviteGate(
    baseUrl: String,
    heldCode: String = "",
    onAccepted: (code: String, token: String, name: String) -> Unit,
) {
    // The way in is Google. The claim call underneath is the same one the code screen used, with
    // the ID token beside the code: a person who used a code before still sends it, so the server
    // binds their Google account to the install they already have instead of making a new one.
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    ai.freein.app.ui.shell.LoginScreen(
        busy = busy,
        error = error,
        onGoogle = {
            if (!busy) {
                busy = true
                error = null
                scope.launch {
                    when (val outcome = googleIdToken(context, ai.freein.app.BuildConfig.GOOGLE_SERVER_CLIENT_ID)) {
                        is GoogleOutcome.Token -> {
                            val result = withContext(Dispatchers.IO) {
                                claim(baseUrl, heldCode, outcome.idToken)
                            }
                            busy = false
                            when (result) {
                                is Claim.Ok -> onAccepted(heldCode, result.token, result.name)
                                is Claim.Rejected -> error = result.message
                                is Claim.Unreachable -> error = result.message
                            }
                        }
                        // A closed picker is not an error and says nothing.
                        GoogleOutcome.Cancelled -> busy = false
                        is GoogleOutcome.Unavailable -> {
                            busy = false
                            error = outcome.message
                        }
                        is GoogleOutcome.Failed -> {
                            busy = false
                            error = outcome.message
                        }
                    }
                }
            }
        },
    )
}

sealed interface Claim {
    /**
     * The code is good. [name] is what the server calls the account and [email] is the Google
     * account it is bound to - both empty when the server did not say, which is the normal case for
     * a person who never signs in.
     */
    data class Ok(val token: String = "", val name: String = "", val email: String = "") : Claim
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
fun claim(baseUrl: String, code: String, idToken: String? = null): Claim {
    // The endpoint's contract: the first claim for a person carries the code and the ID token
    // together and the code is spent there; after that the token alone is enough and no code is
    // spent. A code sent again for an existing account is ignored rather than wasted.
    val body = claimBody(code, idToken).toRequestBody("application/json".toMediaType())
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
                        Claim.Ok(token, nameFrom(text), emailFrom(text))
                    }
                }
                // A refused Google token is its own case with its own reasons, and the reasons are
                // not interchangeable: an expired sign-in and an unverifiable account need
                // different sentences and different next steps.
                response.code == 401 && googleReason(text) != null -> Claim.Rejected(googleMessage(googleReason(text)!!))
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
/**
 * The claim request body, built in one place so it can be read back and checked: the field is
 * exactly `id_token`, snake case, beside `code`, and the code is only sent when there is one.
 */
internal fun claimBody(code: String, idToken: String?): String = buildString {
    append("{")
    if (code.isNotBlank()) append("\"code\":").append(quote(code))
    if (!idToken.isNullOrBlank()) {
        if (code.isNotBlank()) append(",")
        append("\"id_token\":").append(quote(idToken))
    }
    append("}")
}

/** The Google account the claim bound this code to, when the server names one. */
internal fun emailFrom(body: String): String = fieldFrom(body, "email")

/** The server's own code for why a Google token was refused, if this body carries one. */
internal fun googleReason(body: String): String? = try {
    val obj = kotlinx.serialization.json.Json.parseToJsonElement(body)
        .let { it as? kotlinx.serialization.json.JsonObject }
    val code = (obj?.get("code") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    if (code == "google") fieldFrom(body, "error").ifBlank { null } else null
} catch (e: Exception) {
    null
}

/**
 * What to tell the person for each reason the endpoint can give. They are deliberately different:
 * "we could not verify that Google account" is a different situation from "your Google sign-in
 * expired", and one of them is worth trying again while the other is not.
 */
internal fun googleMessage(reason: String): String = when (reason) {
    "expired" -> "That Google sign-in has expired. Sign in with Google again."
    "audience" -> "This build of the app is not recognised by freein's Google sign-in. Update the app."
    "email_unverified" -> "That Google account's email is not verified, so it cannot be used here."
    "not_configured" -> "freein has not finished setting up Google sign-in. Try again later."
    "keys_unreachable" -> "freein could not reach Google to check the sign-in. Try again in a moment."
    "malformed", "bad_signature", "alg", "unknown_key", "issuer" ->
        "freein could not verify that Google account. Try signing in again."
    "no_subject" -> "That Google account did not identify itself. Try a different account."
    else -> "freein could not verify that Google account. Try signing in again."
}

private fun fieldFrom(body: String, key: String): String = try {
    val obj = kotlinx.serialization.json.Json.parseToJsonElement(body)
        .let { it as? kotlinx.serialization.json.JsonObject }
    obj?.get(key)?.let { element ->
        (element as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    }.orEmpty()
} catch (e: Exception) {
    ""
}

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
