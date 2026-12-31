package ai.freein.app.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The bot's console, as an API client.
 *
 * The worker already serves everything the web console uses: `/api/state` for the runs,
 * `/api/app/live` for a turn as it happens, and `/api/say` to start one. This class is only the
 * three calls and the cookie that goes with them, so the app can show the console natively
 * without loading the page.
 *
 * The invite code is exchanged once for the signed cookie the worker issues, exactly as the page
 * does; the app then sends that cookie. The app's own API key is never typed into a web form.
 */
class ConsoleClient(origin: String) {

    /** A refusal the worker answered, with the status kept as a number rather than in the text. */
    class HttpFailure(val status: Int, message: String) : IOException(message)

    private val base = origin.trimEnd('/')
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** `bcode=CODE.signature`, kept by the app and sent on every console call. */
    var cookie: String = ""

    fun enter(code: String): Result<Unit> = runCatching {
        val body = buildJsonObject { put("code", code.trim()) }.toString()
        val req = Request.Builder()
            .url("$base/api/codes/enter")
            .post(body.toRequestBody(JSON))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw HttpFailure(res.code, describe(res.body?.string().orEmpty(), res.code))
            }
            val raw = res.headers("set-cookie").firstOrNull { it.startsWith("bcode=") }
                ?: throw IOException("the worker accepted the code but sent no cookie")
            cookie = raw.substringBefore(';')
        }
    }

    fun state(): Result<JsonObject> = get("/api/state")

    fun say(text: String, allow: Boolean, key: String, engine: String): Result<JsonObject> = runCatching {
        val body = buildJsonObject {
            put("text", text)
            put("allow", allow)
            put("key", key)
            if (engine.isNotBlank()) put("engine", engine)
        }.toString()
        val req = Request.Builder()
            .url("$base/api/say")
            .post(body.toRequestBody(JSON))
            .header("cookie", cookie)
            .build()
        http.newCall(req).execute().use { res ->
            val textBody = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw HttpFailure(res.code, describe(textBody, res.code))
            json.parseToJsonElement(textBody).jsonObject
        }
    }

    fun live(id: String, since: Int): Result<JsonObject> =
        get("/api/app/live?id=${enc(id)}&since=$since&t=${System.currentTimeMillis()}")

    private fun get(path: String): Result<JsonObject> = runCatching {
        val req = Request.Builder().url(base + path).header("cookie", cookie).get().build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw HttpFailure(res.code, describe(text, res.code))
            json.parseToJsonElement(text).jsonObject
        }
    }

    private fun describe(body: String, code: Int): String {
        val msg = runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
        return msg ?: "the console answered $code"
    }

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /** The origin the page lives on, from the endpoint the app already stores. */
        const val PUBLIC_HOST = "https://freein-ai.pages.dev"

        /**
         * Where the console talks. A saved address that is not an http URL falls back to the public
         * host, which is right for someone who typed nonsense and wrong for anything that meant to
         * point somewhere else, so both the input and the decision are printed: a run that ends up
         * on the wrong host has to say so rather than quietly answering from the live site.
         */
        fun originOf(baseUrl: String): String {
            val trimmed = baseUrl.trimEnd('/')
            val cut = trimmed.removeSuffix("/v1")
            val usable = cut.startsWith("http")
            val origin = if (usable) cut else PUBLIC_HOST
            if (!usable) println("CONSOLE-ORIGIN-FALLBACK baseUrl='$baseUrl' origin='$origin'")
            println("CONSOLE-ORIGIN baseUrl='$baseUrl' origin='$origin' fellBack=${!usable}")
            return origin
        }

        fun runsOf(state: JsonObject): JsonArray =
            state["state"]?.jsonObject?.get("runs")?.jsonArray ?: JsonArray(emptyList())
    }
}
