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
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * The invite code is the door: nothing else in the app opens until the server has accepted a
 * code. It is checked against the same endpoint the web page uses, so the codes are the same
 * codes and there is no list in the app to fall out of date.
 */
@Composable
fun InviteGate(baseUrl: String, onAccepted: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val c = Freein.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MascotPublic(modifier = Modifier.size(96.dp), color = c.ink, eyeColor = c.bg)
        Text(
            "freein needs an invite code.",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            "Same codes as the site. If you do not have one, ask whoever sent you here.",
            fontSize = 12.sp,
            color = c.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        OutlinedTextField(
            value = code,
            onValueChange = {
                code = it.uppercase()
                error = null
            },
            singleLine = true,
            placeholder = { Text("Invite code") },
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
                .testTag("invite-code"),
        )
        Button(
            onClick = {
                if (busy || code.isBlank()) return@Button
                busy = true
                error = null
                scope.launch {
                    val result = withContext(Dispatchers.IO) { claim(baseUrl, code.trim()) }
                    busy = false
                    when (result) {
                        is Claim.Ok -> onAccepted(code.trim())
                        is Claim.Rejected -> error = result.message
                        is Claim.Unreachable -> error = "Could not reach freein. Check your connection and try again."
                    }
                }
            },
            enabled = !busy && code.isNotBlank(),
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.ink, contentColor = c.bg),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(top = 12.dp)
                .testTag("invite-submit"),
        ) {
            Text(if (busy) "Checking…" else "Continue", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        error?.let {
            Text(
                it,
                fontSize = 12.sp,
                color = c.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 16.dp)
                    .border(1.dp, c.line2, RoundedCornerShape(15.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("invite-error"),
            )
        }
        Text(
            "The code is checked on freein's server and kept on this phone.",
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = c.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

sealed interface Claim {
    data object Ok : Claim
    data class Rejected(val message: String) : Claim
    data object Unreachable : Claim
}

/** The claim endpoint lives beside the API: /v1 is the API prefix, the app pages sit at the root. */
fun claimUrl(baseUrl: String): String {
    val trimmed = baseUrl.trim().trimEnd('/')
    val origin = if (trimmed.endsWith("/v1")) trimmed.dropLast(3) else trimmed
    return origin + "/api/app/claim"
}

private val client = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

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
                response.isSuccessful -> Claim.Ok
                response.code == 403 || response.code == 400 -> {
                    val message = Regex("\"error\"\\s*:\\s*\"([^\"]*)\"").find(text)?.groupValues?.get(1)
                    Claim.Rejected(if (message.isNullOrBlank()) "That code is not one of ours." else message)
                }
                else -> Claim.Unreachable
            }
        }
    } catch (e: Exception) {
        Claim.Unreachable
    }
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
