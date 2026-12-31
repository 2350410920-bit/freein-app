package ai.freein.app.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * The key a person needs to chat, minted the same way the CLI mints it: POST {install, ttl} to
 * /session, and the token that comes back is the Bearer. An invite on its own unlocks the door but
 * not the API - the endpoint answers 403 to a keyless request - so accepting a code has to end with
 * a key in hand or the app is promising a chat it cannot deliver.
 */
object Session {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** null when the mint did not work; the caller decides what to say, it never invents a key. */
    suspend fun mint(baseUrl: String, installId: String): String? = withContext(Dispatchers.IO) {
        val url = baseUrl.trim().trimEnd('/') + "/session"
        val body = """{"install":"$installId","ttl":3600}""".toRequestBody("application/json".toMediaType())
        try {
            client.newCall(
                Request.Builder()
                    .url(url)
                    .post(body)
                    .header("user-agent", "freein-app")
                    .build()
            ).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) return@withContext null
                JSONObject(text).optString("token").ifBlank { null }
            }
        } catch (e: Exception) {
            null
        }
    }
}
