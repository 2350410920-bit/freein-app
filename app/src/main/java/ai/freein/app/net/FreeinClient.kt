package ai.freein.app.net

import ai.freein.app.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class FunctionCall(val name: String, val arguments: String = "{}")

@Serializable
data class ToolCall(
    val id: String = "",
    val type: String = "function",
    val function: FunctionCall,
)

@Serializable
data class ChatMessage(
    val role: String,
    val content: String? = null,
    val tool_calls: List<ToolCall>? = null,
    val tool_call_id: String? = null,
)

@Serializable
data class ToolDef(val type: String = "function", val function: FunctionDef)

@Serializable
data class FunctionDef(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

@Serializable
data class ModelInfo(val id: String, val label: String? = null)

@Serializable
data class ModelList(val data: List<ModelInfo> = emptyList())

sealed interface StreamEvent {
    data class Text(val delta: String) : StreamEvent
    data class ToolCalls(val calls: List<ToolCall>) : StreamEvent
    data object Done : StreamEvent
}

@Serializable
private data class StreamChunk(val choices: List<StreamChoice> = emptyList())

@Serializable
private data class StreamChoice(val delta: Delta = Delta(), val finish_reason: String? = null)

@Serializable
private data class Delta(val content: String? = null, val tool_calls: List<ToolCallDelta>? = null)

@Serializable
private data class ToolCallDelta(
    val index: Int = 0,
    val id: String? = null,
    val function: FunctionDelta? = null,
)

@Serializable
private data class FunctionDelta(val name: String? = null, val arguments: String? = null)

/**
 * Talks to any OpenAI-compatible endpoint. Nothing is hard-coded beyond the URL the user
 * configures: models come from GET /models and chat from POST /chat/completions.
 */
class FreeinClient {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        // 0 meant a stalled turn hung forever with no way out but killing the app. A stream sends
        // something every few seconds while it works; two minutes of silence is a dead connection.
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun listModels(settings: AppSettings): List<ModelInfo> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(endpoint(settings.baseUrl, "models"))
            .header("Authorization", "Bearer ${settings.apiKey}")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw apiError("models", response.code, body)
            json.decodeFromString(ModelList.serializer(), body).data
        }
    }

    fun stream(
        settings: AppSettings,
        messages: List<ChatMessage>,
        tools: List<ToolDef>,
    ): Flow<StreamEvent> = flow {
        val payload = buildJsonObject {
            put("model", settings.model)
            put("stream", true)
            putJsonArray("messages") {
                for (message in messages) add(json.encodeToJsonElement(ChatMessage.serializer(), message))
            }
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    for (tool in tools) add(json.encodeToJsonElement(ToolDef.serializer(), tool))
                }
                put("tool_choice", "auto")
            }
        }.toString()

        val request = Request.Builder()
            .url(endpoint(settings.baseUrl, "chat/completions"))
            .header("Authorization", "Bearer ${settings.apiKey}")
            .header("Accept", "text/event-stream")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            val body = response.body?.string().orEmpty()
            response.close()
            throw apiError("chat", response.code, body)
        }

        val calls = LinkedHashMap<Int, MutableCall>()
        var finished = false
        response.use { resp ->
            val source = resp.body?.source() ?: throw IOException("chat: empty response body")
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (line.isBlank() || !line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") { finished = true; break }
                val chunk = try {
                    json.decodeFromString(StreamChunk.serializer(), data)
                } catch (e: Exception) {
                    continue
                }
                for (choice in chunk.choices) {
                    if (choice.finish_reason != null) finished = true
                    choice.delta.content?.let { text -> if (text.isNotEmpty()) emit(StreamEvent.Text(text)) }
                    for (delta in choice.delta.tool_calls.orEmpty()) {
                        val acc = calls.getOrPut(delta.index) { MutableCall() }
                        delta.id?.let { acc.id = it }
                        delta.function?.name?.let { acc.name = it }
                        delta.function?.arguments?.let { acc.arguments.append(it) }
                    }
                }
            }
        }

        // A 200 that stops mid-answer used to render as a complete reply - the sponsor line alone
        // looked like the answer. No terminator and no tool call means the turn did not finish.
        if (!finished && calls.isEmpty()) {
            throw IOException("The answer stopped before it finished.\nThe stream ended without [DONE] - run it again.")
        }

        if (calls.isNotEmpty()) {
            val ready = calls.entries.sortedBy { it.key }.map { (_, value) ->
                ToolCall(
                    id = value.id.ifEmpty { "call_${value.name}" },
                    function = FunctionCall(name = value.name, arguments = value.arguments.toString()),
                )
            }
            emit(StreamEvent.ToolCalls(ready))
        }
        emit(StreamEvent.Done)
    }.flowOn(Dispatchers.IO)

    private class MutableCall {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()
    }

    /**
     * What to show when the endpoint refuses. The body is JSON with a message a person can act on and
     * a machine code; the raw body in a red bubble ("HTTP 401 {\"error\":...}") tells them nothing.
     */
    private fun apiError(what: String, status: Int, body: String): IOException {
        val shown = runCatching {
            val o = org.json.JSONObject(body)
            val err = o.optJSONObject("error")
            val message = err?.optString("message").orEmpty().ifBlank { o.optString("message") }
            if (message.isBlank()) return@runCatching ""
            val code = err?.optString("code").orEmpty()
            message + "\n" + listOfNotNull(code.ifBlank { null }, "HTTP $status").joinToString(" · ")
        }.getOrDefault("")
        return IOException(if (shown.isNotBlank()) shown else "$what: HTTP $status " + body.take(200))
    }

    private fun endpoint(baseUrl: String, path: String): String =
        baseUrl.trim().trimEnd('/') + "/" + path
}
